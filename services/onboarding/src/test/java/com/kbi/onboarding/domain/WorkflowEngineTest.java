package com.kbi.onboarding.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The rules of the workflow without a database or a broker. */
class WorkflowEngineTest {
  private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");
  private static final Terms TERMS = new Terms("v1", "a".repeat(64));

  private final WorkflowEngine engine = new WorkflowEngine(TERMS);

  private static Workflow started(int version) {
    return Workflow.start(
        new Workflow.Identity(UUID.randomUUID(), UUID.randomUUID(), "device", version));
  }

  private static Workflow draft() {
    return complete(started(TransitionTable.FIRST));
  }

  private static Workflow complete(Workflow draft) {
    for (String purpose : Steps.REQUIRED_CONSENTS) {
      draft = draft.with(draft.steps().consented(purpose));
    }
    return draft.with(draft.steps().withPasskey());
  }

  private Change answer(Workflow workflow, Step step, String outcome) {
    return engine.answer(
        workflow, new Result(step, outcome, UUID.randomUUID(), TERMS.digest()), NOW);
  }

  private Workflow after(Workflow workflow, Step step, String outcome) {
    return answer(workflow, step, outcome).workflow();
  }

  private Workflow submitted() {
    return engine.submit(draft(), NOW).orElseThrow().workflow();
  }

  private Workflow screened() {
    Workflow screening = after(submitted(), Step.EKYC, "PASSED");
    return after(after(screening, Step.SCREENING, "CLEAR"), Step.PHONE_OWNER, "MATCH");
  }

  private Workflow provisioning() {
    return after(after(screened(), Step.DECISION, "APPROVE"), Step.SIGNING, "SIGNED");
  }

  @Test
  void submittingStartsTheDocumentCheckWithTimeLimit() {
    Change change = engine.submit(draft(), NOW).orElseThrow();

    assertThat(change.workflow().status()).isEqualTo(ApplicationStatus.EKYC_PENDING);
    assertThat(change.commands()).containsExactly(Step.EKYC);
    assertThat(change.timers())
        .containsExactly(new Timer(TimerKind.STEP_LIMIT, NOW.plus(Duration.ofHours(24))));
  }

  @Test
  void screeningWaitsForBothAnswersInEitherOrder() {
    Workflow screening = after(submitted(), Step.EKYC, "INCONCLUSIVE");

    Change first = answer(screening, Step.PHONE_OWNER, "UNAVAILABLE");
    Change second = answer(first.workflow(), Step.SCREENING, "HIT");

    assertThat(first.answered()).isEqualTo(Step.PHONE_OWNER);
    assertThat(first.transitions()).isEmpty();
    assertThat(second.workflow().status()).isEqualTo(ApplicationStatus.DECISION_PENDING);
    assertThat(second.commands()).containsExactly(Step.DECISION);
  }

  @Test
  void documentCheckOutcomesLeadOnBackOrOut() {
    assertThat(after(submitted(), Step.EKYC, "RECAPTURE").status())
        .isEqualTo(ApplicationStatus.DRAFT);
    assertThat(after(submitted(), Step.EKYC, "FAILED").status())
        .isEqualTo(ApplicationStatus.REJECTED);
    assertThat(answer(submitted(), Step.EKYC, "SOMETHING").ignored()).isEqualTo("unknown-outcome");
  }

  @Test
  void decisionsAndReviewsLeadToSigningReviewOrTheEnd() {
    Workflow review = after(screened(), Step.DECISION, "REVIEW");

    assertThat(review.status()).isEqualTo(ApplicationStatus.IN_REVIEW);
    assertThat(after(screened(), Step.DECISION, "REJECT").status())
        .isEqualTo(ApplicationStatus.REJECTED);
    assertThat(after(review, Step.REVIEW, "APPROVE").status())
        .isEqualTo(ApplicationStatus.SIGNING_PENDING);
    assertThat(after(review, Step.REVIEW, "REJECT").status()).isEqualTo(ApplicationStatus.REJECTED);
    assertThat(after(review, Step.REVIEW, "MORE_INFORMATION").status())
        .isEqualTo(ApplicationStatus.DRAFT);
    assertThat(answer(screened(), Step.DECISION, "MAYBE").ignored()).isEqualTo("unknown-outcome");
  }

  @Test
  void signatureCountsForTheCurrentTermsOnly() {
    Workflow signing = after(screened(), Step.DECISION, "APPROVE");

    Change other =
        engine.answer(signing, new Result(Step.SIGNING, "SIGNED", null, "b".repeat(64)), NOW);
    Change none = engine.answer(signing, new Result(Step.SIGNING, "SIGNED", null, null), NOW);

    assertThat(other.ignored()).isEqualTo("other-terms");
    assertThat(none.ignored()).isEqualTo("other-terms");
  }

  @Test
  void anApplicationThatSignedBeforeGoesStraightToProvisioning() {
    Workflow signed = provisioning();
    Workflow again = signed.moved(ApplicationStatus.DECISION_PENDING, null);

    assertThat(after(again, Step.DECISION, "APPROVE").status())
        .isEqualTo(ApplicationStatus.PROVISIONING);
  }

  @Test
  void oldScreeningIsRepeatedBeforeProvisioning() {
    Workflow signing = after(screened(), Step.DECISION, "APPROVE");

    Change change =
        engine.answer(
            signing,
            new Result(Step.SIGNING, "SIGNED", null, TERMS.digest()),
            NOW.plus(Duration.ofHours(25)));

    assertThat(change.workflow().status()).isEqualTo(ApplicationStatus.SCREENING_PENDING);
    assertThat(change.commands()).containsExactly(Step.SCREENING);
    assertThat(change.transitions()).hasSize(2);
  }

  @Test
  void compensationRunsInReverseOrder() {
    Workflow recovery = after(provisioning(), Step.PROVISIONING, "ATTEMPTS_EXHAUSTED");
    Workflow compensating =
        engine.fire(recovery, WorkflowEvent.OPERATOR_ABANDONED, NOW).orElseThrow().workflow();

    assertThat(answer(compensating, Step.CREDENTIAL_DISABLE, "DONE").commands())
        .isEqualTo(Set.of(Step.CLOSURE));
    assertThat(answer(compensating, Step.CLOSURE, "DONE").commands())
        .isEqualTo(Set.of(Step.TERMS_VOID));
    assertThat(after(compensating, Step.TERMS_VOID, "DONE").status())
        .isEqualTo(ApplicationStatus.FAILED);
  }

  @Test
  void provisioningResultsCompleteOrAskForAnOperator() {
    assertThat(after(provisioning(), Step.PROVISIONING, "ACCOUNT_CREATED").status())
        .isEqualTo(ApplicationStatus.COMPLETED);
    assertThat(answer(provisioning(), Step.PROVISIONING, "LATER").ignored())
        .isEqualTo("unknown-outcome");
  }

  @Test
  void anAnswerThatDoesNotFitTheStatusIsIgnored() {
    assertThat(answer(draft(), Step.EKYC, "PASSED").ignored()).isEqualTo("not-expected");
    assertThat(engine.fire(draft(), WorkflowEvent.OPERATOR_RETRIED, NOW)).isEmpty();
  }

  @Test
  void dueTimersRaiseTheEventOfTheStatus() {
    assertThat(WorkflowEngine.due(ApplicationStatus.DRAFT, TimerKind.DRAFT_EXPIRY))
        .contains(WorkflowEvent.DRAFT_EXPIRED);
    assertThat(WorkflowEngine.due(ApplicationStatus.EKYC_PENDING, TimerKind.STEP_LIMIT))
        .contains(WorkflowEvent.STEP_TIMED_OUT);
    assertThat(WorkflowEngine.due(ApplicationStatus.PROVISIONING, TimerKind.STEP_LIMIT))
        .contains(WorkflowEvent.ATTEMPTS_EXHAUSTED);
    assertThat(WorkflowEngine.due(ApplicationStatus.SIGNING_PENDING, TimerKind.SIGNING_LIMIT))
        .contains(WorkflowEvent.SIGNING_EXPIRED);
  }

  @Test
  void theCustomerIsToldOnlyNeutralReasons() {
    for (WorkflowEvent event : WorkflowEvent.values()) {
      assertThat(NeutralReason.of(event).orElse("NONE"))
          .isIn(
              "NONE",
              "CAPTURE_AGAIN",
              "INFORMATION_NEEDED",
              "TRY_AGAIN",
              "NOT_APPROVED",
              "EXPIRED",
              "CANCELLED",
              "NOT_COMPLETED");
    }
  }

  @Test
  void theNextActionFollowsTheStatusAndTheStepsDone() {
    Workflow fresh = started(TransitionTable.FIRST);
    Workflow consented = fresh;
    for (String purpose : Steps.REQUIRED_CONSENTS) {
      consented = consented.with(consented.steps().consented(purpose));
    }

    assertThat(NextAction.of(fresh)).isEqualTo(NextAction.GIVE_CONSENT);
    assertThat(NextAction.of(consented)).isEqualTo(NextAction.REGISTER_PASSKEY);
    assertThat(NextAction.of(draft())).isEqualTo(NextAction.CAPTURE_AND_SUBMIT);
    assertThat(NextAction.of(submitted())).isEqualTo(NextAction.WAIT);
    assertThat(NextAction.of(after(screened(), Step.DECISION, "APPROVE")))
        .isEqualTo(NextAction.WAIT);
    assertThat(NextAction.of(after(screened(), Step.DECISION, "REJECT")))
        .isEqualTo(NextAction.NONE);
  }

  private Workflow approvedWithAcceptance() {
    Workflow draft = complete(started(TransitionTable.TERMS_ACCEPTANCE));
    Workflow screening =
        after(engine.submit(draft, NOW).orElseThrow().workflow(), Step.EKYC, "PASSED");
    Workflow deciding = after(after(screening, Step.SCREENING, "CLEAR"), Step.PHONE_OWNER, "MATCH");
    return after(deciding, Step.DECISION, "APPROVE");
  }

  @Test
  void theSecondVersionAsksForNoSignatureBeforeTheAcceptance() {
    Workflow waiting = approvedWithAcceptance();

    assertThat(waiting.status()).isEqualTo(ApplicationStatus.SIGNING_PENDING);
    assertThat(NextAction.of(waiting)).isEqualTo(NextAction.SIGN_TERMS);

    Change accepted = engine.accept(waiting, TERMS).orElseThrow();

    assertThat(accepted.commands()).containsExactly(Step.SIGNING);
    assertThat(accepted.transitions()).isEmpty();
    assertThat(accepted.timers()).isEmpty();
    assertThat(NextAction.of(accepted.workflow())).isEqualTo(NextAction.WAIT);
    assertThat(after(accepted.workflow(), Step.SIGNING, "SIGNED").status())
        .isEqualTo(ApplicationStatus.PROVISIONING);
  }

  @Test
  void onlyTheTermsInForceAreAcceptedOnceAndOnlyWhileTheyAreAwaited() {
    Workflow waiting = approvedWithAcceptance();
    Workflow accepted = engine.accept(waiting, TERMS).orElseThrow().workflow();

    assertThat(engine.accept(waiting, new Terms("v2", "b".repeat(64)))).isEmpty();
    assertThat(engine.accept(waiting, new Terms("v2", TERMS.digest()))).isEmpty();
    assertThat(engine.accept(accepted, TERMS)).isEmpty();
    assertThat(engine.accept(draft(), TERMS)).isEmpty();
    // An application of the first version never waits for an acceptance.
    assertThat(engine.accept(after(screened(), Step.DECISION, "APPROVE"), TERMS)).isEmpty();
  }

  @Test
  void theAcceptedTermsCountWhenNewOnesAppear() {
    Workflow accepted = engine.accept(approvedWithAcceptance(), TERMS).orElseThrow().workflow();
    var newer = new WorkflowEngine(new Terms("v2", "b".repeat(64)));

    Change signed =
        newer.answer(accepted, new Result(Step.SIGNING, "SIGNED", null, TERMS.digest()), NOW);

    assertThat(accepted.termsToSign(newer.terms())).isEqualTo(TERMS);
    assertThat(signed.workflow().status()).isEqualTo(ApplicationStatus.PROVISIONING);
  }

  @Test
  void newStatusNeedsNewAcceptance() {
    Workflow accepted = engine.accept(approvedWithAcceptance(), TERMS).orElseThrow().workflow();

    Workflow again = accepted.moved(ApplicationStatus.SIGNING_PENDING, null);

    assertThat(again.accepted()).isNull();
    assertThat(NextAction.of(again)).isEqualTo(NextAction.SIGN_TERMS);
  }

  @Test
  void resendsDoubleUpToOneHourWithJitter() {
    assertThat(RetrySchedule.after(1, 1)).isEqualTo(Duration.ofMinutes(1));
    assertThat(RetrySchedule.after(2, 1)).isEqualTo(Duration.ofMinutes(2));
    assertThat(RetrySchedule.after(3, 0)).isEqualTo(Duration.ofSeconds(192));
    assertThat(RetrySchedule.after(50, 1)).isEqualTo(Duration.ofHours(1));
  }

  @Test
  void unknownVersionsAndMalformedTermsAreRefused() {
    assertThatThrownBy(() -> TransitionTable.forVersion(3))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new Terms("v1", "short")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Terms("not a version", TERMS.digest()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void stepsNameTheirCommandsTopicsAndCompensations() {
    for (Step step : Step.values()) {
      assertThat(step.command()).endsWith("-requested");
      assertThat(step.resultTopic()).endsWith(".v1");
      assertThat(step.code()).isLowerCase();
    }
    assertThat(Step.REVIEW.sentAgain()).isFalse();
    assertThat(Step.EKYC.nextCompensation()).isEmpty();
  }

  @Test
  void approvalOfTheFirstVersionAsksForTheSignatureWithItsLimit() {
    Change approved = answer(screened(), Step.DECISION, "APPROVE");

    assertThat(approved.commands()).containsExactly(Step.SIGNING);
    assertThat(approved.timers()).extracting(Timer::kind).containsExactly(TimerKind.SIGNING_LIMIT);
  }

  @Test
  void approvalOfTheSecondVersionAsksForNothingYet() {
    Workflow draft = complete(started(TransitionTable.TERMS_ACCEPTANCE));
    Workflow screening =
        after(engine.submit(draft, NOW).orElseThrow().workflow(), Step.EKYC, "PASSED");
    Workflow deciding = after(after(screening, Step.SCREENING, "CLEAR"), Step.PHONE_OWNER, "MATCH");

    assertThat(answer(deciding, Step.DECISION, "APPROVE").commands()).isEmpty();
  }

  @Test
  void eachStatusChangeHasTheNextNumberAndItsReason() {
    Workflow submitted = submitted();
    Workflow rejected = after(submitted, Step.EKYC, "FAILED");

    assertThat(submitted.sequence()).isEqualTo(1);
    assertThat(rejected.sequence()).isEqualTo(2);
    assertThat(submitted.reason()).isNull();
    assertThat(rejected.reason()).isEqualTo("NOT_APPROVED");
  }

  @Test
  void eachAnswerIsKeptAsWhatItIs() {
    Workflow screening = after(submitted(), Step.EKYC, "PASSED");
    UUID check = UUID.randomUUID();
    var screened =
        engine.answer(screening, new Result(Step.SCREENING, "CLEAR", check, null), NOW).workflow();
    var owned = after(screening, Step.PHONE_OWNER, "MISMATCH");

    assertThat(screened.checks().screeningCheckId()).isEqualTo(check);
    assertThat(screened.checks().phoneOwner()).isNull();
    assertThat(owned.checks().screeningCheckId()).isNull();
    assertThat(owned.checks().phoneOwner()).isEqualTo("MISMATCH");
  }

  @Test
  void reviewKeepsTheDecisionThatAskedForIt() {
    UUID decision = UUID.randomUUID();
    Workflow review =
        engine
            .answer(screened(), new Result(Step.DECISION, "REVIEW", decision, null), NOW)
            .workflow();

    assertThat(review.checks().decisionId()).isEqualTo(decision);
    assertThat(after(review, Step.REVIEW, "APPROVE").checks().decisionId()).isEqualTo(decision);
  }

  @Test
  void draftIsCompleteOnlyWithEveryConsentAndThePasskey() {
    Steps all = draft().steps();

    assertThat(all.complete()).isTrue();
    assertThat(new Steps(all.consents(), false).complete()).isFalse();
    assertThat(new Steps(Set.of("DATA_PROCESSING"), true).complete()).isFalse();
  }

  @Test
  void onlyTheReviewByPeopleIsNotAskedForAgain() {
    assertThat(Step.values()).filteredOn(step -> !step.sentAgain()).containsExactly(Step.REVIEW);
    assertThat(Step.PHONE_OWNER.code()).isEqualTo("phone-owner");
    assertThat(WorkflowEvent.EKYC_COMPLETED.code()).isEqualTo("ekyc-completed");
  }
}
