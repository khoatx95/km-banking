package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The workflow of an application from its start to each of its ends (PRD-001). */
class FlowIT extends Stack {
  private String nextAction(UUID application) {
    return api()
        .get(path(application, ""), customer(application))
        .json()
        .get("nextAction")
        .asString();
  }

  /** The names of the commands written for the application, in their order. */
  private List<String> commands(UUID application) {
    return owner()
        .sql(
            "select topic from outbox_event where message_key = :key and topic like"
                + " '%-requested.v1' order by created_at, topic")
        .param("key", application.toString())
        .query(String.class)
        .list();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  void anApplicationGoesFromDraftToCompleted() {
    UUID application = completed();

    assertThat(status(application)).isEqualTo("COMPLETED");
    assertThat(events(application, "onboarding.status-changed.v1")).hasSize(6);
    assertThat(commands(application))
        .containsExactly(
            "onboarding.ekyc-requested.v1",
            "onboarding.phone-owner-requested.v1",
            "onboarding.screening-requested.v1",
            "onboarding.decision-requested.v1",
            "onboarding.signing-requested.v1",
            "onboarding.provisioning-requested.v1");
    assertThat(rows("workflow_timer", application)).isZero();
    assertThat(nextAction(application)).isEqualTo("NONE");
  }

  @Test
  @Tag("FLOW-002")
  @Tag("TX-008")
  void stepsThatDoNotFitTheStatusAreRefusedAndChangeNothing() {
    UUID draft = draft();
    var early = step(draft, "submissions", "too-early", "");
    assertThat(early.status()).isEqualTo(409);
    assertThat(early.json().get("reason").asString()).isEqualTo("STEPS_MISSING");

    UUID application = completed();
    assertThat(step(application, "cancellations", "late", "").status()).isEqualTo(409);
    assertThat(consent(application, "BIOMETRIC", "late-consent").status()).isEqualTo(409);
    assertThat(api().post(path(application, "retries"), operator(), "").status()).isEqualTo(409);
    assertThat(status(application)).isEqualTo("COMPLETED");
    assertThat(status(draft)).isEqualTo("DRAFT");
  }

  @Test
  @Tag("FLOW-004")
  void failedCheckOrRejectionEndsTheApplication() {
    UUID failed = submitted();
    answerEkyc(failed, "FAILED");
    UUID rejected = screened();
    answerDecision(rejected, "REJECT");

    for (UUID application : List.of(failed, rejected)) {
      var view = api().get(path(application, ""), customer(application)).json();
      assertThat(view.get("status").asString()).isEqualTo("REJECTED");
      assertThat(view.get("reasonCode").asString()).isEqualTo("NOT_APPROVED");
    }
  }

  @Test
  @Tag("FLOW-004")
  void unsignedTermsExpireAndUnansweredStepReturnsTheDraft() {
    UUID unsigned = screened();
    answerDecision(unsigned, "APPROVE");
    timePasses(unsigned);
    UUID silent = submitted();
    timePasses(silent);

    assertThat(status(unsigned)).isEqualTo("EXPIRED");
    assertThat(status(silent)).isEqualTo("DRAFT");
    assertThat(api().get(path(silent, ""), customer(silent)).json().get("reasonCode").asString())
        .isEqualTo("TRY_AGAIN");
    assertThat(nextAction(silent)).isEqualTo("CAPTURE_AND_SUBMIT");
  }

  @Test
  void draftWithoutActivityExpires() {
    UUID application = draft();

    timePasses(application);

    assertThat(status(application)).isEqualTo("EXPIRED");
  }

  @Test
  void reviewApprovesRejectsOrAsksForMore() {
    UUID approved = screened();
    answerDecision(approved, "REVIEW");
    answer(approved, "REVIEW", "review.case-decided.v1", Map.of("outcome", "APPROVE"));
    UUID more = screened();
    answerDecision(more, "REVIEW");
    answer(more, "REVIEW", "review.case-decided.v1", Map.of("outcome", "MORE_INFORMATION"));
    UUID refused = screened();
    answerDecision(refused, "REVIEW");
    answer(refused, "REVIEW", "review.case-decided.v1", Map.of("outcome", "REJECT"));

    assertThat(status(approved)).isEqualTo("SIGNING_PENDING");
    assertThat(status(more)).isEqualTo("DRAFT");
    assertThat(status(refused)).isEqualTo("REJECTED");
  }

  @Test
  void anOutdatedScreeningIsRepeatedBeforeTheAccount() {
    UUID application = screened();
    answerDecision(application, "APPROVE");
    owner()
        .sql(
            "update application_workflow set screened_at = now() - interval '25 hours' where"
                + " application_id = :id")
        .param("id", application)
        .update();

    answerSigning(application);

    assertThat(status(application)).isEqualTo("SCREENING_PENDING");
  }

  @Test
  @Tag("FLOW-005")
  @Tag("CONS-006")
  @Tag("FLOW-006")
  void anAbandonedApplicationIsUndoneInReverseOrder() {
    UUID application = provisioning();
    answer(
        application,
        "PROVISIONING",
        "provisioning.attempts-exhausted.v1",
        Map.of("reasonCodes", List.of("CORE_UNAVAILABLE")));
    assertThat(status(application)).isEqualTo("MANUAL_RECOVERY");

    assertThat(api().post(path(application, "abandonments"), operator(), "").status())
        .isEqualTo(200);
    answer(application, "CREDENTIAL_DISABLE", "identity.credential-disabled.v1", Map.of());
    publish(CLOSED_TOPIC, closure(application, command(application, "CLOSURE")));
    answer(application, "TERMS_VOID", "document.terms-voided.v1", Map.of());

    assertThat(status(application)).isEqualTo("FAILED");
    assertThat(commands(application))
        .endsWith(
            "onboarding.credential-disable-requested.v1",
            "onboarding.closure-requested.v1",
            "onboarding.terms-void-requested.v1");
    assertThat(rows("workflow_command", application) - openCommands(application))
        .isEqualTo(rows("workflow_command", application));
  }

  @Test
  @Tag("FLOW-006")
  void anOperatorRetriesTheProvisioning() {
    UUID application = provisioning();
    timePasses(application);
    assertThat(status(application)).isEqualTo("MANUAL_RECOVERY");

    assertThat(api().post(path(application, "retries"), operator(), "").status()).isEqualTo(200);
    answer(application, "PROVISIONING", "provisioning.account-created.v1", Map.of());

    assertThat(status(application)).isEqualTo("COMPLETED");
  }

  @Test
  @Tag("FLOW-006")
  @Tag("FLOW-007")
  void anUnansweredCommandIsSentAgainWithTheSameIdAndAnsweredOnce() {
    UUID application = submitted();
    UUID command = command(application, "EKYC");
    owner()
        .sql("update workflow_command set next_send_at = now() where application_id = :id")
        .param("id", application)
        .update();

    dueWork.runDue();

    assertThat(events(application, "onboarding.ekyc-requested.v1"))
        .hasSize(2)
        .allMatch(event -> event.contains(command.toString()));
    var first =
        result(
            "ekyc.check-completed.v1",
            application,
            command,
            Map.of("outcome", "PASSED", "checkId", UUID.randomUUID().toString()));
    var again =
        result(
            "ekyc.check-completed.v1",
            application,
            command,
            Map.of("outcome", "FAILED", "checkId", UUID.randomUUID().toString()));
    publish("ekyc.check-completed.v1", first);
    publish("ekyc.check-completed.v1", again);

    assertThat(status(application)).isEqualTo("SCREENING_PENDING");
    assertThat(audited(application)).contains("event-ignored");
    assertThat(
            owner()
                .sql(
                    "select ignored_reason from workflow_transition where application_id = :id and"
                        + " ignored_reason is not null")
                .param("id", application)
                .query(String.class)
                .list())
        .containsExactly("no-open-command");
  }

  @Test
  @Tag("FLOW-007")
  void signatureOfOtherTermsDoesNotCount() {
    UUID application = screened();
    answerDecision(application, "APPROVE");

    answer(
        application, "SIGNING", "document.terms-signed.v1", Map.of("termsDigest", "b".repeat(64)));

    assertThat(status(application)).isEqualTo("SIGNING_PENDING");
  }

  private long openCommands(UUID application) {
    return owner()
        .sql(
            "select count(*) from workflow_command where application_id = :id and closed_at is"
                + " null")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  private static Map<String, Object> closure(UUID application, UUID command) {
    var event = closed(application, "2026-01-05");
    event.put("data", Map.of("closedOn", "2026-01-05", "commandId", command.toString()));
    return event;
  }
}
