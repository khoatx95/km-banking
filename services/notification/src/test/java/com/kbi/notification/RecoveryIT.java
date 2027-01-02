package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.notification.application.port.in.RecoveryUseCase;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Messages about suspensions and recoveries (PRD-005 FR-024 to FR-026). */
class RecoveryIT extends Stack {
  private static final String SUSPENDED = "identity.credentials-suspended.v1";
  private static final String CHANGED = "identity.recovery-status-changed.v1";

  @Autowired RecoveryUseCase recoveries;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void suspended(UUID application) {
    publish(
        SUSPENDED,
        Events.envelope(
            "identity", "credentials-suspended", 1, application, Map.of("cause", "CUSTOMER")));
  }

  private void changed(UUID application, UUID recovery, String status, long sequence) {
    publish(CHANGED, statusOf(application, recovery, status, sequence));
  }

  private static Map<String, Object> statusOf(
      UUID application, UUID recovery, String status, long sequence) {
    return Events.envelope(
        "identity",
        "recovery-status-changed",
        sequence,
        application,
        Map.of("recoveryId", recovery.toString(), "status", status));
  }

  private int target(String path, String token, String deviceToken) {
    return api()
        .send("PUT", path, token, "{\"deviceToken\":\"" + deviceToken + "\"}", "application/json")
        .status();
  }

  private int newDevice(UUID recovery, String deviceToken) {
    return target(
        "/v1/recoveries/" + recovery + "/push-target",
        Settings.ISSUER.recovery(recovery),
        deviceToken);
  }

  private static String targetOf(UUID application) {
    return owner()
        .sql("select max(device_token) from push_target where application_id = :id")
        .param("id", application)
        .query(String.class)
        .optional()
        .orElse(null);
  }

  private static long kinds(UUID application, String kind) {
    return owner()
        .sql("select count(*) from message where application_id = :id and kind = :kind")
        .param("id", application)
        .param("kind", kind)
        .query(Long.class)
        .single();
  }

  // PRD-005 AC-019
  @Test
  void suspensionIsToldOnEveryChannelAtOnceAndTheReceiptStopsNone() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    assertThat(target("/v1/applications/" + application + "/push-target", step(application), "old"))
        .isEqualTo(204);

    suspended(application);
    assertThat(
            api()
                .post(
                    "/v1/applications/"
                        + application
                        + "/messages/"
                        + message(application)
                        + "/receipt",
                    step(application),
                    "")
                .status())
        .isEqualTo(204);
    dispatch();

    assertThat(others().sent(PUSH, application)).hasSize(1);
    assertThat(others().sent(SMS, application)).hasSize(1);
    assertThat(others().sent(EMAIL, application)).hasSize(1);
    assertThat(kinds(application, "CREDENTIALS_SUSPENDED")).isEqualTo(1);
    // The contract of message-sent knows no such kind yet, so nothing is published (DEC-048).
    assertThat(events(application, SENT_TOPIC)).isEmpty();
  }

  // PRD-005 AC-019: each status that the customer must know of is told once.
  @Test
  void eachStatusOfTheRecoveryIsToldOnceAndItsMessagesNameIt() {
    UUID application = applicant().application();
    UUID recovery = UUID.randomUUID();

    changed(application, recovery, "STARTED", 1);
    changed(application, recovery, "CHECKING", 2);
    changed(application, recovery, "STARTED", 3);
    changed(application, recovery, "CHECKING", 4);
    changed(application, recovery, "WAITING", 5);
    // An older status that arrives late changes nothing.
    changed(application, recovery, "STARTED", 1);
    changed(application, recovery, "IN_REVIEW", 6);
    changed(application, recovery, "REJECTED", 7);

    assertThat(kinds(application, "RECOVERY_STARTED")).isEqualTo(1);
    assertThat(kinds(application, "RECOVERY_WAITING")).isEqualTo(1);
    assertThat(kinds(application, "RECOVERY_REJECTED")).isEqualTo(1);
    assertThat(rows("message", application)).isEqualTo(3);
    assertThat(
            owner()
                .sql("select count(*) from message where recovery_id = :id")
                .param("id", recovery)
                .query(Long.class)
                .single())
        .isEqualTo(3);
  }

  // PRD-005 AC-020
  @Test
  void theNewDeviceGetsPushMessagesOnlyOnceTheRecoveryCompleted() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    UUID recovery = UUID.randomUUID();
    assertThat(target("/v1/applications/" + application + "/push-target", step(application), "old"))
        .isEqualTo(204);
    assertThat(newDevice(recovery, "new")).isEqualTo(204);

    changed(application, recovery, "STARTED", 1);
    dispatch();
    assertThat(others().sent(PUSH, application))
        .hasSize(1)
        .allMatch(call -> call.body().contains("\"old\""));
    assertThat(targetOf(application)).isEqualTo("old");

    changed(application, recovery, "WAITING", 2);
    changed(application, recovery, "COMPLETED", 3);
    dispatch();

    assertThat(targetOf(application)).isEqualTo("new");
    // The push of the wait was still due: it is dropped, so the completion alone goes out.
    assertThat(others().sent(PUSH, application))
        .hasSize(2)
        .last()
        .matches(call -> call.body().contains("\"new\""));
    assertThat(tries(application, "PUSH")).containsExactly("SENT", "DROPPED", "SENT");
  }

  @Test
  void withoutNewTargetTheEarlierOneIsDeletedAndOneToldLateAppliesAtOnce() {
    UUID application = applicant().application();
    UUID recovery = UUID.randomUUID();
    assertThat(target("/v1/applications/" + application + "/push-target", step(application), "old"))
        .isEqualTo(204);

    changed(application, recovery, "COMPLETED", 1);
    assertThat(targetOf(application)).isNull();

    assertThat(newDevice(recovery, "late")).isEqualTo(204);
    assertThat(targetOf(application)).isEqualTo("late");
  }

  @Test
  void recoveryThatEndsOtherwiseForgetsTheNewTarget() {
    UUID application = applicant().application();
    UUID recovery = UUID.randomUUID();
    assertThat(newDevice(recovery, "new")).isEqualTo(204);

    changed(application, recovery, "CANCELLED", 1);
    assertThat(newDevice(recovery, "again")).isEqualTo(204);

    assertThat(
            owner()
                .sql("select count(push_token) from recovery where recovery_id = :id")
                .param("id", recovery)
                .query(Long.class)
                .single())
        .isZero();
    assertThat(targetOf(application)).isNull();
    assertThat(kinds(application, "RECOVERY_CANCELLED")).isEqualTo(1);
  }

  // SAD-005 Recovery token: it reaches its own recovery and no application.
  @Test
  void eachTokenReachesOnlyItsOwnPaths() {
    UUID application = UUID.randomUUID();
    UUID recovery = UUID.randomUUID();
    String token = Settings.ISSUER.recovery(recovery);

    assertThat(target("/v1/applications/" + application + "/push-target", token, "x"))
        .isEqualTo(404);
    assertThat(target("/v1/applications/" + recovery + "/push-target", token, "x")).isEqualTo(404);
    assertThat(target("/v1/recoveries/" + UUID.randomUUID() + "/push-target", token, "x"))
        .isEqualTo(404);
    assertThat(target("/v1/recoveries/" + application + "/push-target", step(application), "x"))
        .isEqualTo(404);
    assertThat(target("/v1/recoveries/" + recovery + "/push-target", null, "x")).isEqualTo(401);
  }

  // PRD-005 AC-019
  @Test
  void waitThatNoChannelAcceptedIsToldAgainUntilOneDoes() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    UUID recovery = UUID.randomUUID();
    // Nothing to send to: no push target, no number and no address.
    Map<String, String> phones = new LinkedHashMap<>(others().phones);
    others().phones.remove(application.toString());
    others().emails.remove(application.toString());
    changed(application, recovery, "WAITING", 1);
    dispatch();

    recoveries.repeatUnreached();
    assertThat(kinds(application, "RECOVERY_WAITING")).as("within the hour").isEqualTo(1);

    anHourPasses(application);
    recoveries.repeatUnreached();
    assertThat(kinds(application, "RECOVERY_WAITING")).isEqualTo(2);
    recoveries.repeatUnreached();
    assertThat(kinds(application, "RECOVERY_WAITING")).as("one round at a time").isEqualTo(2);

    others().phones.put(application.toString(), phones.get(application.toString()));
    dispatch();
    anHourPasses(application);
    recoveries.repeatUnreached();
    assertThat(kinds(application, "RECOVERY_WAITING")).as("accepted").isEqualTo(2);
    assertThat(others().sent(SMS, application)).hasSize(1);
  }

  private static void anHourPasses(UUID application) {
    owner()
        .sql(
            "update message set created_at = created_at - interval '61 minutes'"
                + " where application_id = :id")
        .param("id", application)
        .update();
  }
}
