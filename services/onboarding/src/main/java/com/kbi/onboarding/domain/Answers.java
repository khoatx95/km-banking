package com.kbi.onboarding.domain;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** What each answer to a command does. */
final class Answers {
  private final WorkflowEngine engine;
  private final Workflow workflow;
  private final Instant now;

  Answers(WorkflowEngine engine, Workflow workflow, Instant now) {
    this.engine = engine;
    this.workflow = workflow;
    this.now = now;
  }

  Change apply(Result result) {
    return switch (result.step()) {
      case EKYC -> ekyc(result);
      case SCREENING, PHONE_OWNER -> screened(result);
      case DECISION -> decided(result);
      case REVIEW -> reviewed(result);
      case SIGNING -> signed(result);
      case PROVISIONING -> provisioned(result);
      default -> compensated(result.step());
    };
  }

  private Change ekyc(Result result) {
    Workflow known = workflow.with(workflow.checks().ekyc(id(result)));
    return switch (result.outcome()) {
      // An inconclusive check goes on; the risk decision sends it to review (PRD-001 FR-031).
      case "PASSED", "INCONCLUSIVE" -> move(known, WorkflowEvent.EKYC_COMPLETED);
      case "RECAPTURE" -> move(known, WorkflowEvent.RECAPTURE_REQUESTED);
      case "FAILED" -> move(known, WorkflowEvent.EKYC_FAILED);
      default -> Change.none(workflow, "unknown-outcome");
    };
  }

  private Change screened(Result result) {
    Checks checks =
        result.step() == Step.SCREENING
            ? workflow.checks().screening(id(result), now)
            : workflow.checks().phoneOwner(result.outcome());
    Workflow known = workflow.with(checks);
    if (checks.screeningCheckId() == null || checks.phoneOwner() == null) {
      return Change.progress(known, result.step(), Set.of());
    }
    return move(known, WorkflowEvent.SCREENING_COMPLETED);
  }

  private Change decided(Result result) {
    Workflow known = workflow.with(workflow.checks().decision(id(result)));
    boolean signed = engine.terms().digest().equals(workflow.checks().signedTermsDigest());
    return switch (result.outcome()) {
      case "APPROVE" ->
          move(
              known,
              signed ? WorkflowEvent.RISK_APPROVED_ALREADY_SIGNED : WorkflowEvent.RISK_APPROVED);
      case "REVIEW" -> move(known, WorkflowEvent.REVIEW_REQUIRED);
      case "REJECT" -> move(known, WorkflowEvent.RISK_REJECTED);
      default -> Change.none(workflow, "unknown-outcome");
    };
  }

  private Change reviewed(Result result) {
    Workflow known = workflow.with(workflow.checks().decision(null));
    boolean signed = engine.terms().digest().equals(workflow.checks().signedTermsDigest());
    return switch (result.outcome()) {
      case "APPROVE" ->
          move(
              known,
              signed
                  ? WorkflowEvent.REVIEW_APPROVED_ALREADY_SIGNED
                  : WorkflowEvent.REVIEW_APPROVED);
      case "REJECT" -> move(known, WorkflowEvent.REVIEW_REJECTED);
      case "MORE_INFORMATION" -> move(known, WorkflowEvent.INFORMATION_REQUESTED);
      default -> Change.none(workflow, "unknown-outcome");
    };
  }

  private Change signed(Result result) {
    String digest = result.termsDigest();
    if (digest == null || !digest.equals(workflow.termsToSign(engine.terms()).digest())) {
      // The signature covers other terms than the customer has to sign: it does not count.
      return Change.none(workflow, "other-terms");
    }
    return move(workflow.with(workflow.checks().signed(digest)), WorkflowEvent.TERMS_SIGNED);
  }

  private Change provisioned(Result result) {
    return switch (result.outcome()) {
      case "ACCOUNT_CREATED" -> move(workflow, WorkflowEvent.ACCOUNT_CREATED);
      case "ATTEMPTS_EXHAUSTED" -> move(workflow, WorkflowEvent.ATTEMPTS_EXHAUSTED);
      default -> Change.none(workflow, "unknown-outcome");
    };
  }

  private Change compensated(Step step) {
    return step.nextCompensation()
        .map(next -> Change.progress(workflow, step, EnumSet.of(next)))
        .orElseGet(() -> move(workflow, WorkflowEvent.COMPENSATION_COMPLETED));
  }

  private Change move(Workflow known, WorkflowEvent event) {
    return engine.fire(known, event, now).orElseGet(() -> Change.none(workflow, "not-expected"));
  }

  private static UUID id(Result result) {
    return Objects.requireNonNull(result.reference(), "the result names no check");
  }
}
