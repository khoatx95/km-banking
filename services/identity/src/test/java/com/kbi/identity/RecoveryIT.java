package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Replacing the credentials of a customer on a new device (PRD-005). */
class RecoveryIT extends RecoveryStack {
  private static String field(Api.Answer answer, String name) {
    return answer.json().get(name).asString();
  }

  /** PRD-005 AC-001, AC-018. */
  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void customerWithoutTheOldDeviceGetsNewCredentialsAfterTheWait() {
    Applicant applicant = completed();
    final UUID application = applicant.application();
    Phone fresh = new Phone();
    Recovering recovery = started(applicant, fresh);
    assertThat(field(status(recovery), "nextAction")).isEqualTo("GIVE_CONSENT");
    submit(recovery);
    assertThat(statusOf(recovery.id())).isEqualTo("CHECKING");

    checked(recovery, "PASSED");
    awaitStatus(recovery, "WAITING");
    // The earlier credentials are stopped while the wait runs, and nothing is activated yet.
    assertThat(oldDeviceToken(applicant)).isEqualTo(404);
    assertThat(deviceKeyOf(application)).isEqualTo(applicant.phone().deviceKey());
    assertThat(status(recovery).body()).contains("\"applicationId\":null");
    startWait(recovery.id());
    awaitStatus(recovery, "COMPLETED");

    assertThat(deviceKeyOf(application)).isEqualTo(fresh.deviceKey());
    assertThat(activeCredentials(application)).isEqualTo(2);
    assertThat(authentication(application, fresh, 1)).isEqualTo("ACCEPTED");
    assertThat(oldDeviceToken(applicant)).isEqualTo(422);
    assertThat(field(status(recovery), "applicationId")).isEqualTo(application.toString());
    var replaced = events(application, REPLACED);
    assertThat(replaced).hasSize(1);
    var event = Events.JSON.readTree(replaced.getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "CredentialsReplaced", event)).isEmpty();
    assertThat(event.get("data").get("reasonCode").asString()).isEqualTo("WAIT_ENDED");
    assertThat(
            Contracts.problems(
                "asyncapi.yaml",
                "RecoveryStatusChanged",
                Events.JSON.readTree(events(application, RECOVERY_STATUS).getLast())))
        .isEmpty();
    assertThat(
            Contracts.problems(
                "asyncapi.yaml",
                "RecoveryCheckRequested",
                Events.JSON.readTree(events(application, CHECK_REQUESTED).getLast())))
        .isEmpty();
    assertThat(audited(application))
        .contains(
            "recovery-started",
            "recovery-passkey-registered",
            "recovery-consent-recorded",
            "recovery-checked",
            "recovery-owner-checked",
            "credentials-replaced");
    // A replaced key never works again (FR-020).
    assertThat(bind(UUID.randomUUID(), applicant.subject(), applicant.phone().deviceKey()).status())
        .isEqualTo(409);
  }

  /** PRD-005 AC-002. */
  @Test
  @Tag("FLOW-001")
  void confirmationOfTheOldDeviceCompletesWithoutWaiting() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);
    var given =
        api()
            .post(
                path(recovery.application(), "recovery-challenges"),
                bff(),
                "{\"purpose\":\"CONFIRM\"}");
    assertThat(given.status()).as(given.body()).isEqualTo(201);
    String text = "CONFIRM:" + field(given, "recoveryId") + ":" + field(given, "challenge");
    String body =
        "{\"challengeId\":\""
            + field(given, "challengeId")
            + "\",\"signature\":\""
            + applicant.phone().signText(text)
            + "\"}";
    String path = path(recovery.application(), "recovery-confirmations");

    var confirmed = api().keyed(path, bff(), "confirm-1", body);

    assertThat(confirmed.status()).as(confirmed.body()).isEqualTo(204);
    assertThat(api().keyed(path, bff(), "confirm-1", body).status()).isEqualTo(204);
    checked(recovery, "PASSED");
    awaitStatus(recovery, "COMPLETED");
    assertThat(newest(recovery, REPLACED).get("reasonCode").asString())
        .isEqualTo("EARLIER_CREDENTIAL");
    assertThat(activeCredentials(recovery.application())).isEqualTo(2);
  }

  /** PRD-005 AC-012. */
  @Test
  @Tag("FLOW-003")
  void warningSignSendsTheRecoveryToReviewWithTheSameNeutralReason() {
    Applicant applicant = completed();
    others().owner = "MISMATCH";
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);
    checked(recovery, "INCONCLUSIVE");
    awaitStatus(recovery, "IN_REVIEW");
    others().owner = "MATCH";

    assertThat(field(status(recovery), "reason")).isEqualTo("UNDER_REVIEW");
    var requested = newest(recovery, REVIEW_REQUESTED);
    assertThat(requested.get("reasonCodes").toString())
        .contains("check-inconclusive", "sim-owner-mismatch");
    assertThat(
            Contracts.problems(
                "asyncapi.yaml",
                "RecoveryReviewRequested",
                Events.JSON.readTree(events(recovery.application(), REVIEW_REQUESTED).getLast())))
        .isEmpty();

    decided(recovery, "REJECT");
    awaitStatus(recovery, "REJECTED");
    assertThat(field(status(recovery), "reason")).isEqualTo("IDENTITY_NOT_CONFIRMED");
    assertThat(authentication(recovery.application(), applicant.phone(), 1)).isEqualTo("ACCEPTED");
  }

  /** PRD-005 AC-014, AC-024. */
  @Test
  @Tag("FLOW-003")
  void objectionDuringTheWaitGoesToReviewAndDismissingItCompletes() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);
    checked(recovery, "PASSED");
    awaitStatus(recovery, "WAITING");
    startWait(recovery.id());
    owner()
        .sql("update recovery_timer set due_at = now() + interval '1 hour' where recovery_id = :id")
        .param("id", recovery.id())
        .update();
    var given =
        api()
            .post(
                path(recovery.application(), "recovery-challenges"),
                bff(),
                "{\"purpose\":\"OBJECT\"}");
    String text = "OBJECT:" + field(given, "recoveryId") + ":" + field(given, "challenge");

    var objected =
        api()
            .keyed(
                path(recovery.application(), "recovery-objections"),
                bff(),
                "object-1",
                "{\"challengeId\":\""
                    + field(given, "challengeId")
                    + "\",\"signature\":\""
                    + applicant.phone().signText(text)
                    + "\"}");

    assertThat(objected.status()).as(objected.body()).isEqualTo(204);
    assertThat(statusOf(recovery.id())).isEqualTo("IN_REVIEW");
    assertThat(newest(recovery, REVIEW_REQUESTED).get("objection").get("duringWait").asBoolean())
        .isTrue();
    decided(recovery, "APPROVE");
    awaitStatus(recovery, "COMPLETED");
    assertThat(newest(recovery, REPLACED).get("reasonCode").asString()).isEqualTo("REVIEW_DECIDED");
  }

  /** PRD-005 AC-014. */
  @Test
  @Tag("FLOW-003")
  void objectionThatSupportRecordsCountsWhenTheChecksEnd() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);
    String body = numberBody(applicant.number());

    var answer = api().post("/v1/support-objections", support(), body);

    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    assertThat(field(answer, "outcome")).isEqualTo("DONE");
    assertThat(api().post("/v1/support-objections", operator(), body).status()).isEqualTo(403);
    assertThat(
            field(
                api().post("/v1/support-objections", support(), numberBody(newNumber())),
                "outcome"))
        .isEqualTo("NO_ACCOUNT");
    checked(recovery, "PASSED");
    awaitStatus(recovery, "IN_REVIEW");
    assertThat(newest(recovery, REVIEW_REQUESTED).get("objection").get("source").asString())
        .isEqualTo("SUPPORT");
  }

  /** PRD-005 AC-024. */
  @Test
  @Tag("FLOW-003")
  void approvedRecoveryWaitsWhenNothingConfirmedIt() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);
    checked(recovery, "INCONCLUSIVE");
    awaitStatus(recovery, "IN_REVIEW");

    decided(recovery, "APPROVE");

    awaitStatus(recovery, "WAITING");
    assertThat(deviceKeyOf(recovery.application())).isEqualTo(applicant.phone().deviceKey());
  }

  /** PRD-005 AC-013. */
  @Test
  @Tag("FLOW-003")
  void cancelledRecoveryLeavesTheEarlierCredentialsWorking() {
    Applicant applicant = completed();
    Phone fresh = new Phone();
    Recovering recovery = started(applicant, fresh);
    submit(recovery);
    checked(recovery, "PASSED");
    awaitStatus(recovery, "WAITING");

    var cancelled = step(recovery, "cancellation", "cancel-1", "");

    assertThat(cancelled.status()).as(cancelled.body()).isEqualTo(200);
    assertThat(field(cancelled, "status")).isEqualTo("CANCELLED");
    assertThat(step(recovery, "cancellation", "cancel-1", "").body()).isEqualTo(cancelled.body());
    assertThat(step(recovery, "cancellation", "cancel-2", "").status()).isEqualTo(409);
    assertThat(authentication(recovery.application(), applicant.phone(), 1)).isEqualTo("ACCEPTED");
    assertThat(authentication(recovery.application(), fresh, 2)).isEqualTo("REFUSED");
    assertThat(rows("revoked_credential", recovery.application())).isZero();
  }

  /** PRD-005 AC-005, AC-006, AC-016. */
  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-003")
  @Tag("FLOW-007")
  void stepsNeedTheProofAndTheTokenOfExactlyThisRecovery() {
    Applicant applicant = completed();
    UUID verification = recoveryVerified(applicant.number());
    Phone fresh = new Phone();
    assertThat(start(UUID.randomUUID(), key(), fresh).status()).isEqualTo(404);
    var first = start(verification, "start-1", fresh);
    assertThat(first.status()).as(first.body()).isEqualTo(201);
    assertThat(start(verification, "start-1", fresh).body()).isEqualTo(first.body());
    assertThat(start(verification, "start-1", new Phone()).status()).isEqualTo(409);
    assertThat(start(verification, "start-2", fresh).status()).isIn(404, 409, 422);
    assertThat(first.body())
        .doesNotContain(applicant.application().toString())
        .doesNotContain(applicant.number());
    UUID id = UUID.fromString(field(first, "recoveryId"));
    var recovery = new Recovering(id, applicant, fresh, recoveryToken(id, fresh));

    // Another device signs nothing that counts here.
    var challenge = api().post(one(id, "challenges"), bff(), "").json();
    var forged =
        api()
            .post(
                one(id, "tokens"),
                bff(),
                "{\"challengeId\":\""
                    + challenge.get("challengeId").asString()
                    + "\",\"signature\":\""
                    + applicant.phone().sign(challenge.get("challenge").asString())
                    + "\"}");
    assertThat(forged.status()).isEqualTo(422);
    // The token of this recovery opens nothing else, and no other recovery.
    assertThat(api().get(one(UUID.randomUUID(), "status"), recovery.token()).status())
        .isEqualTo(404);
    assertThat(api().get(path(applicant.application(), "contact"), recovery.token()).status())
        .isIn(401, 403, 404);
    assertThat(api().get(one(id, "status"), bff()).status()).isEqualTo(401);
    assertThat(step(recovery, "submission", key(), "").status()).isEqualTo(409);
  }

  /** PRD-005 FR-008, AC-007. */
  @Test
  @Tag("FLOW-003")
  void secondDeviceCancelsTheFirstRecoveryAndGoesToReview() {
    Applicant applicant = completed();
    Recovering first = started(applicant, new Phone());

    Recovering second = started(applicant, new Phone());

    assertThat(statusOf(first.id())).isEqualTo("CANCELLED");
    submit(second);
    checked(second, "PASSED");
    awaitStatus(second, "IN_REVIEW");
    assertThat(newest(second, REVIEW_REQUESTED).get("reasonCodes").toString())
        .contains("other-device");
  }

  /** What document needs for the files of a recovery, and nobody else reads (SAD-005). */
  @Test
  @Tag("CONTRACT-005")
  @Tag("AUTHZ-001")
  void onlyDocumentReadsRecoveryRecords() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    String path = "/v1/recoveries/" + recovery.id();
    String document = Settings.ISSUER.service("document");

    var before = api().get(path, document);

    assertThat(before.status()).as(before.body()).isEqualTo(200);
    assertThat(field(before, "applicationId")).isEqualTo(recovery.application().toString());
    assertThat(before.json().get("consentRecorded").asBoolean()).isFalse();
    assertThat(consent(recovery, key()).status()).isEqualTo(200);
    assertThat(api().get(path, document).json().get("consentRecorded").asBoolean()).isTrue();
    assertThat(api().get(path, bff()).status()).isEqualTo(403);
    assertThat(api().get(path, recovery.token()).status()).isEqualTo(401);
  }

  @Test
  @Tag("FLOW-003")
  void capturesThatDoNotPassAreAskedForAgain() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);

    checked(recovery, "RECAPTURE");

    awaitStatus(recovery, "STARTED");
    assertThat(field(status(recovery), "reason")).isEqualTo("CAPTURE_AGAIN");
    assertThat(step(recovery, "submission", key(), "").status()).isEqualTo(200);
    checked(recovery, "FAILED");
    awaitStatus(recovery, "REJECTED");
    assertThat(field(status(recovery), "reason")).isEqualTo("IDENTITY_NOT_CONFIRMED");
  }

  /** PRD-005 FR-027. */
  @Test
  @Tag("FLOW-004")
  void timersSendAnUnansweredCheckBackAndExpireAnIdleRecovery() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);

    elapse(recovery.id(), "CHECK_LIMIT");
    awaitStatus(recovery, "STARTED");
    elapse(recovery.id(), "START_EXPIRY");
    awaitStatus(recovery, "EXPIRED");

    assertThat(authentication(recovery.application(), applicant.phone(), 1)).isEqualTo("ACCEPTED");
  }

  /** PRD-005 FR-027: an unanswered command is sent again with the same command ID. */
  @Test
  @Tag("FLOW-004")
  void unansweredCommandIsSentAgain() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    submit(recovery);
    String command = newest(recovery, CHECK_REQUESTED).get("commandId").asString();

    owner()
        .sql(
            "update recovery_command set next_send_at = now() - interval '1 second' where"
                + " recovery_id = :id and step = 'EKYC_CHECK'")
        .param("id", recovery.id())
        .update();

    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> events(recovery.application(), CHECK_REQUESTED).size() == 2);
    assertThat(newest(recovery, CHECK_REQUESTED).get("commandId").asString()).isEqualTo(command);
  }

  /** PRD-005 AC-021. */
  @Test
  @Tag("FLOW-004")
  void cancelledRecoveryIsErasedAfterThirtyDaysUnlessHeld() {
    Applicant applicant = completed();
    Recovering recovery = started(applicant, new Phone());
    assertThat(step(recovery, "cancellation", key(), "").status()).isEqualTo(200);
    String old =
        "update recovery set ended_at = now() - interval '29 days' where recovery_id = :id";
    owner().sql(old).param("id", recovery.id()).update();
    assertThat(erase(recovery.id())).isFalse();
    owner().sql(old.replace("29", "31")).param("id", recovery.id()).update();
    publish(HOLD_TOPIC, hold(recovery.application(), nextSequence(), "PLACE"));
    assertThat(erase(recovery.id())).isFalse();
    publish(HOLD_TOPIC, hold(recovery.application(), nextSequence(), "LIFT"));

    assertThat(erase(recovery.id())).isTrue();

    assertThat(rows("recovery", recovery.application())).isZero();
  }

  private boolean erase(UUID recovery) {
    return runtime()
        .sql("select erase_recovery(:id)")
        .param("id", recovery)
        .query(Boolean.class)
        .single();
  }
}
