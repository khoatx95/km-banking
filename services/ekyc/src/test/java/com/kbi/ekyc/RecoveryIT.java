package com.kbi.ekyc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.ekyc.application.port.in.EraseExpiredUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * The check of the captures of a recovery (PRD-005 FR-011 to FR-014 and FR-029), against the
 * contracts of the others.
 */
class RecoveryIT extends Stack {
  private static final List<String> KINDS = List.of("SELFIE", "PORTRAIT", "CHIP");

  @Autowired MeterRegistry metrics;
  @Autowired EraseExpiredUseCase erasure;

  /** A recovery whose captures the document service holds, of an application with an account. */
  private record Recovering(UUID application, UUID recovery) {}

  @AfterEach
  void repair() {
    others().reset();
  }

  private static Recovering recovering() {
    Applicant applicant = applicant();
    UUID recovery = UUID.randomUUID();
    others().recoveries.put(recovery.toString(), KINDS);
    return new Recovering(applicant.application(), recovery);
  }

  private static Map<String, Object> command(Recovering of, UUID commandId) {
    return Events.envelope(
        "identity",
        "recovery-check-requested",
        nextSequence(),
        of.application(),
        Map.of("recoveryId", of.recovery().toString(), "commandId", commandId.toString()));
  }

  private static Map<String, Object> changed(
      Recovering of, String status, long sequence, Instant at) {
    Map<String, Object> event =
        Events.envelope(
            "identity",
            "recovery-status-changed",
            sequence,
            of.application(),
            Map.of("recoveryId", of.recovery().toString(), "status", status));
    event.put("time", at.toString());
    return event;
  }

  private JsonNode recoveryCheck(Recovering of) {
    publish(RECOVERY_REQUESTED, command(of, UUID.randomUUID()));
    return Events.JSON.readTree(events(of.application(), RECOVERY_CHECKED).getLast()).get("data");
  }

  private JsonNode details(JsonNode result) {
    return api().get("/v1/checks/" + result.get("checkId").asString(), risk()).json();
  }

  private List<String> reasonsOf(JsonNode result) {
    return details(result).get("reasonCodes").valueStream().map(JsonNode::asString).toList();
  }

  private static String outcome(JsonNode result) {
    return result.get("outcome").asString();
  }

  /** AC-010: a customer with a reissued card passes, and no customer data changes. */
  @Test
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void captureThatMatchesBothFacesPassesAndChangesNoCustomerData() {
    Recovering of = recovering();

    JsonNode result = recoveryCheck(of);

    assertThat(outcome(result)).isEqualTo("PASSED");
    assertThat(result.get("recoveryId").asString()).isEqualTo(of.recovery().toString());
    var event = Events.JSON.readTree(events(of.application(), RECOVERY_CHECKED).getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "EkycRecoveryChecked", event)).isEmpty();
    JsonNode details = details(result);
    assertThat(details.get("type").asString()).isEqualTo("RECOVERY");
    JsonNode evidence = details.get("evidence");
    assertThat(evidence.get("faceMatchScore").asDouble()).isEqualTo(0.97);
    assertThat(evidence.get("onboardingFaceMatchScore").asDouble()).isEqualTo(0.93);
    assertThat(details.toString()).doesNotContain("NGUYEN", "001090000001", "1990-01-01");
    assertThat(events(of.application(), COMPLETED)).isEmpty();
    assertThat(others().received("/v1/applications/" + of.application() + "/data-versions"))
        .isEmpty();
    assertThat(others().received("identity-data"))
        .noneMatch(request -> request.body().contains(of.application().toString()));
    assertThat(audited(of.application())).containsExactly("recovery-checked");
  }

  /** AC-009 and AC-010: changed chip data, another identity number and another face fail. */
  @Test
  @Tag("FLOW-004")
  void anotherCardOrAnotherFaceFailsOnTheThirdCapture() {
    Recovering of = recovering();
    others().accountNumber = "001090000009";
    final JsonNode first = recoveryCheck(of);
    others().accountNumber = "001090000001";
    others().earlierLikeness = 0.2;
    final JsonNode second = recoveryCheck(of);
    others().earlierLikeness = 0.93;
    others().portraitFile = new byte[] {1};

    JsonNode third = recoveryCheck(of);

    assertThat(outcome(first)).isEqualTo("RECAPTURE");
    assertThat(reasonsOf(first)).containsExactly("identity-number-differs");
    assertThat(outcome(second)).isEqualTo("RECAPTURE");
    assertThat(reasonsOf(second)).containsExactly("face-mismatch-onboarding");
    assertThat(outcome(third)).isEqualTo("FAILED");
    assertThat(reasonsOf(third)).containsExactly("portrait-not-from-chip");
    assertThat(rows("recovery_capture_attempt", of.application())).isEqualTo(3);
    assertThat(rows("capture_attempt", of.application())).isZero();
    others().reset();
    assertThat(outcome(recoveryCheck(of))).isEqualTo("FAILED");
  }

  @Test
  void missingCaptureUsesNoAttempt() {
    Recovering of = recovering();
    others().recoveries.put(of.recovery().toString(), List.of("SELFIE", "CHIP"));

    JsonNode result = recoveryCheck(of);

    assertThat(outcome(result)).isEqualTo("RECAPTURE");
    assertThat(reasonsOf(result)).containsExactly("capture-missing");
    assertThat(details(result).get("evidence").isNull()).isTrue();
    assertThat(rows("recovery_capture_attempt", of.application())).isZero();
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-006")
  @Tag("RESOURCE-003")
  void checkIsPostponedWhileProviderIsDownAndAnsweredOnceStored() {
    Recovering of = recovering();
    UUID command = UUID.randomUUID();
    var postponed = metrics.counter("kbi.ekyc.checks.postponed");
    final double before = postponed.count();
    others().failing.put("face-matches", 503);
    Events.publish(RECOVERY_REQUESTED, command(of, command));
    await().atMost(Duration.ofSeconds(30)).until(() -> postponed.count() > before);
    assertThat(events(of.application(), RECOVERY_CHECKED)).isEmpty();

    others().reset();
    publish(RECOVERY_REQUESTED, command(of, command));
    publish(RECOVERY_REQUESTED, command(of, command));

    assertThat(events(of.application(), RECOVERY_CHECKED)).hasSize(2);
    assertThat(rows("ekyc_check", of.application())).isEqualTo(1);
  }

  /** FR-029: 30 days after a cancellation the checks are erased, unless a hold keeps them. */
  @Test
  @Tag("FLOW-007")
  void checksOfCancelledRecoveryAreErasedAfterThirtyDaysUnlessHeld() {
    Recovering ended = recovering();
    Recovering held = recovering();
    Recovering completed = recovering();
    for (Recovering of : List.of(ended, held, completed)) {
      others().likeness = 0.2;
      recoveryCheck(of);
    }
    Instant longAgo = Instant.now().minus(40, ChronoUnit.DAYS);
    publish(HOLD_TOPIC, hold(held.application(), 1, "PLACE"));
    publish(RECOVERY_STATUS, changed(ended, "CANCELLED", 3, longAgo));
    publish(RECOVERY_STATUS, changed(held, "EXPIRED", 3, longAgo));
    publish(RECOVERY_STATUS, changed(completed, "COMPLETED", 3, longAgo));
    // An older status that arrives late changes nothing.
    publish(RECOVERY_STATUS, changed(ended, "STARTED", 1, longAgo));

    erasure.measureOverdue();
    assertThat(metrics.get("kbi.ekyc.recoveries.overdue").gauge().value()).isEqualTo(1);
    erasure.eraseExpired();

    assertThat(rows("ekyc_check", ended.application())).isZero();
    assertThat(rows("recovery_capture_attempt", ended.application())).isZero();
    assertThat(rows("ekyc_check", held.application())).isEqualTo(1);
    assertThat(rows("ekyc_check", completed.application())).isEqualTo(1);
    assertThat(audited(ended.application())).contains("recovery-erased");
    erasure.measureOverdue();
    assertThat(metrics.get("kbi.ekyc.recoveries.overdue").gauge().value()).isZero();
  }
}
