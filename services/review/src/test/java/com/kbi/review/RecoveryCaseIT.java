package com.kbi.review;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.review.application.port.in.EraseExpiredUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Cases about a recovery of credentials (PRD-005 FR-018 and FR-029, SAD-005). */
class RecoveryCaseIT extends Stack {
  @Autowired MeterRegistry metrics;
  @Autowired EraseExpiredUseCase erasure;

  /** An application with an account, and a recovery with its check and captures. */
  private record Recovering(Applicant applicant, UUID recovery, UUID check, Others.File selfie) {
    UUID application() {
      return applicant.application();
    }
  }

  @AfterEach
  void repair() {
    others().reset();
  }

  private static Recovering recovering() {
    Applicant applicant = applicant();
    UUID recovery = UUID.randomUUID();
    var selfie = new Others.File(UUID.randomUUID(), "SELFIE", "image/jpeg", "a-new-selfie");
    others()
        .captures
        .put(
            recovery.toString(),
            List.of(
                selfie,
                new Others.File(UUID.randomUUID(), "CHIP", "application/json", CHIP),
                new Others.File(UUID.randomUUID(), "PORTRAIT", "image/jpeg", "a-portrait")));
    return new Recovering(applicant, recovery, others().ekyc(applicant.application()), selfie);
  }

  private static Map<String, Object> command(
      Recovering of, UUID commandId, Map<String, Object> objection, String... reasons) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", commandId.toString());
    data.put("recoveryId", of.recovery().toString());
    data.put("checkId", of.check().toString());
    data.put("reasonCodes", List.of(reasons));
    if (!objection.isEmpty()) {
      data.put("objection", objection);
    }
    return Events.envelope(
        "identity", "recovery-review-requested", nextSequence(), of.application(), data);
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

  /** Sends the recovery to review and returns the ID of the newest case. */
  private String sent(Recovering of, UUID commandId, Map<String, Object> objection) {
    publish(RECOVERY_REQUESTED, command(of, commandId, objection, "other-device"));
    return owner()
        .sql("select case_id from review_case where command_id = :command")
        .param("command", commandId)
        .query(UUID.class)
        .single()
        .toString();
  }

  private String sent(Recovering of) {
    return sent(of, UUID.randomUUID(), Map.of());
  }

  private JsonNode details(String caseId) {
    return api().get("/v1/cases/" + caseId, rita()).json();
  }

  private static String status(String caseId) {
    return owner()
        .sql("select status from review_case where case_id = cast(:id as uuid)")
        .param("id", caseId)
        .query(String.class)
        .single();
  }

  private void decide(String caseId, String outcome, String reason) {
    claim(caseId, rita());
    propose(caseId, rita(), outcome, reason);
    claim(caseId, minh());
    assertThat(confirm(caseId, minh(), true).status()).isEqualTo(200);
  }

  /** AC-023: the queue marks the case as a recovery, and it shows both selfies only. */
  @Test
  @Tag("FLOW-001")
  @Tag("CONTRACT-005")
  void caseOfRecoveryShowsBothSelfiesAndItsReasons() {
    Recovering of = recovering();

    String caseId = sent(of);

    JsonNode details = details(caseId);
    JsonNode found = details.get("reviewCase");
    assertThat(found.get("type").asString()).isEqualTo("RECOVERY");
    assertThat(found.get("riskReasons").valueStream().map(JsonNode::asString))
        .containsExactly("other-device");
    assertThat(found.get("objection").isNull()).isTrue();
    assertThat(details.get("risk").isNull()).isTrue();
    assertThat(details.get("screening").isNull()).isTrue();
    assertThat(details.get("ekyc").get("faceMatchScore").asDouble()).isEqualTo(0.97);
    assertThat(details.get("files").valueStream().map(file -> file.get("kind").asString()))
        .containsExactly("RECOVERY_SELFIE", "SELFIE");
    assertThat(
            api()
                .get("/v1/cases?limit=100", rita())
                .json()
                .get("items")
                .valueStream()
                .filter(item -> item.get("caseId").asString().equals(caseId))
                .map(item -> item.get("type").asString()))
        .containsExactly("RECOVERY");

    claim(caseId, rita());
    var newer = openFile(caseId, of.selfie().fileId());
    var earlier = openFile(caseId, of.applicant().selfie());

    assertThat(newer.status()).as(newer.body()).isEqualTo(200);
    assertThat(newer.body()).isEqualTo("a-new-selfie");
    assertThat(earlier.status()).isEqualTo(200);
    assertThat(openFile(caseId, of.applicant().chip()).status()).isEqualTo(404);
    assertThat(api().post("/v1/cases/" + caseId + "/identity-openings", rita(), "").status())
        .isEqualTo(404);
    assertThat(audited(of.application()))
        .containsExactly("case-opened", "case-assigned", "file-opened", "file-opened");
  }

  private Api.Answer openFile(String caseId, UUID fileId) {
    return api().post("/v1/cases/" + caseId + "/files/" + fileId + "/openings", rita(), "");
  }

  /** AC-014: two people decide, and only identity is told. */
  @Test
  @Tag("FLOW-003")
  @Tag("IDEM-001")
  void decisionGoesToItsOwnChannelAndIsRepeatedForTheSameCommand() {
    Recovering of = recovering();
    UUID command = UUID.randomUUID();
    String caseId = sent(of, command, Map.of());
    claim(caseId, rita());
    propose(caseId, rita(), "APPROVE", "identity-confirmed");
    assertThat(confirm(caseId, rita(), true).status()).isEqualTo(403);
    claim(caseId, minh());
    confirm(caseId, minh(), true);

    publish(RECOVERY_REQUESTED, command(of, command, Map.of(), "other-device"));

    assertThat(events(of.application(), RECOVERY_DECIDED)).hasSize(2);
    assertThat(events(of.application(), DECIDED)).isEmpty();
    var event = Events.JSON.readTree(events(of.application(), RECOVERY_DECIDED).getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "ReviewRecoveryDecided", event)).isEmpty();
    assertThat(event.get("data").get("recoveryId").asString()).isEqualTo(of.recovery().toString());
    assertThat(event.get("data").get("commandId").asString()).isEqualTo(command.toString());
    assertThat(rows("review_case", of.application())).isEqualTo(1);
  }

  /** AC-014: an objection during a review replaces the case, which then shows it. */
  @Test
  @Tag("FLOW-004")
  void newCommandReplacesTheWaitingCaseAndShowsTheObjection() {
    Recovering of = recovering();
    String first = sent(of);
    claim(first, rita());
    propose(first, rita(), "APPROVE", "identity-confirmed");

    final String second =
        sent(
            of,
            UUID.randomUUID(),
            Map.of(
                "source",
                "SUPPORT",
                "at",
                "2026-12-30T03:00:00Z",
                "duringWait",
                true,
                "staff",
                "sam"));

    assertThat(status(first)).isEqualTo("CLOSED");
    claim(first, minh());
    assertThat(confirm(first, minh(), true).status()).isEqualTo(409);
    JsonNode objection = details(second).get("reviewCase").get("objection");
    assertThat(objection.get("source").asString()).isEqualTo("SUPPORT");
    assertThat(objection.get("duringWait").asBoolean()).isTrue();
    assertThat(objection.get("staff").asString()).isEqualTo("sam");
    assertThat(events(of.application(), RECOVERY_DECIDED)).isEmpty();
  }

  @Test
  @Tag("FLOW-007")
  void endedRecoveryClosesItsCaseAndTakesNoNewOne() {
    Recovering of = recovering();
    String caseId = sent(of);
    // The application ended long ago: a late status of it leaves the case of the recovery.
    publish(STATUS, statusChanged(of.application(), "COMPLETED", 50));
    assertThat(status(caseId)).isEqualTo("OPEN");
    publish(RECOVERY_STATUS, changed(of, "IN_REVIEW", 2, Instant.now()));
    assertThat(status(caseId)).isEqualTo("OPEN");

    publish(RECOVERY_STATUS, changed(of, "CANCELLED", 3, Instant.now()));
    publish(RECOVERY_REQUESTED, command(of, UUID.randomUUID(), Map.of(), "objection"));

    assertThat(status(caseId)).isEqualTo("CLOSED");
    assertThat(rows("review_case", of.application())).isEqualTo(1);
  }

  /** FR-029: 30 days after an expiry the cases are erased, unless a hold keeps them. */
  @Test
  void casesOfExpiredRecoveryAreErasedAfterThirtyDaysUnlessHeld() {
    Recovering ended = recovering();
    Recovering held = recovering();
    Recovering completed = recovering();
    decide(sent(ended), "REJECT", "suspected-fraud");
    sent(held);
    sent(completed);
    Instant longAgo = Instant.now().minus(40, ChronoUnit.DAYS);
    publish(HOLD_TOPIC, hold(held.application(), 1, "PLACE"));
    publish(RECOVERY_STATUS, changed(ended, "EXPIRED", 3, longAgo));
    publish(RECOVERY_STATUS, changed(held, "CANCELLED", 3, longAgo));
    publish(RECOVERY_STATUS, changed(completed, "COMPLETED", 3, longAgo));

    erasure.measureOverdue();
    assertThat(metrics.get("kbi.review.recoveries.overdue").gauge().value()).isEqualTo(1);
    erasure.eraseExpired();

    assertThat(rows("review_case", ended.application())).isZero();
    assertThat(rows("review_case", held.application())).isEqualTo(1);
    assertThat(rows("review_case", completed.application())).isEqualTo(1);
    assertThat(audited(ended.application())).contains("recovery-erased");
    erasure.measureOverdue();
    assertThat(metrics.get("kbi.review.recoveries.overdue").gauge().value()).isZero();
  }
}
