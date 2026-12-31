package com.kbi.onboarding.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The rules of the workflow as a pure function: an application and an event give the new
 * application, the commands and the timers. Nothing here knows a database, a broker or a framework.
 */
public final class WorkflowEngine {
  /** A screening older than this is repeated before the account is created (PRD-001 FR-028). */
  public static final Duration SCREENING_FRESH = Duration.ofHours(24);

  private final Terms terms;

  /** Creates the engine for the terms that customers sign now. */
  public WorkflowEngine(Terms terms) {
    this.terms = terms;
  }

  /** The terms that customers sign now. */
  public Terms terms() {
    return terms;
  }

  /** The event applied, or nothing when it does not apply in the status of the application. */
  public Optional<Change> fire(Workflow workflow, WorkflowEvent event, Instant now) {
    var table = TransitionTable.forVersion(workflow.identity().version());
    Optional<ApplicationStatus> next = table.next(workflow.status(), event);
    if (next.isEmpty()) {
      return Optional.empty();
    }
    List<Transition> transitions = new ArrayList<>();
    Workflow moved = move(workflow, event, next.get(), transitions);
    if (moved.status() == ApplicationStatus.PROVISIONING && stale(moved, now)) {
      var again = table.next(moved.status(), WorkflowEvent.SCREENING_OUTDATED).orElseThrow();
      moved = move(moved, WorkflowEvent.SCREENING_OUTDATED, again, transitions);
    }
    return Optional.of(StatusEntry.of(moved, transitions, now));
  }

  /**
   * The customer's acceptance of the terms: it asks for the signature without a change of status,
   * so that the signing limit goes on. Empty when the application waits for no acceptance or when
   * the terms are not those in force (PRD-004 FR-010).
   */
  public Optional<Change> accept(Workflow workflow, Terms seen) {
    boolean awaited =
        workflow.status() == ApplicationStatus.SIGNING_PENDING
            && workflow.needsAcceptance()
            && workflow.accepted() == null;
    if (!awaited || !terms.equals(seen)) {
      return Optional.empty();
    }
    return Optional.of(
        new Change(
            workflow.accepting(seen), List.of(), Set.of(Step.SIGNING), List.of(), null, null));
  }

  /** The application with every consent and step ready, checked again from the start. */
  public Optional<Change> submit(Workflow workflow, Instant now) {
    return fire(workflow.with(workflow.checks().again()), WorkflowEvent.APPLICATION_SUBMITTED, now);
  }

  /** The answer to an open command. */
  public Change answer(Workflow workflow, Result result, Instant now) {
    return new Answers(this, workflow, now).apply(result);
  }

  /** The event that a due timer raises in the status of the application. */
  public static Optional<WorkflowEvent> due(ApplicationStatus status, TimerKind timer) {
    return switch (timer) {
      case DRAFT_EXPIRY -> Optional.of(WorkflowEvent.DRAFT_EXPIRED);
      case SIGNING_LIMIT -> Optional.of(WorkflowEvent.SIGNING_EXPIRED);
      case STEP_LIMIT ->
          Optional.of(
              status == ApplicationStatus.PROVISIONING
                  ? WorkflowEvent.ATTEMPTS_EXHAUSTED
                  : WorkflowEvent.STEP_TIMED_OUT);
    };
  }

  private static boolean stale(Workflow workflow, Instant now) {
    Instant screened = workflow.checks().screenedAt();
    return screened == null || screened.plus(SCREENING_FRESH).isBefore(now);
  }

  private static Workflow move(
      Workflow workflow, WorkflowEvent event, ApplicationStatus to, List<Transition> transitions) {
    transitions.add(new Transition(workflow.status(), event, to));
    return workflow.moved(to, NeutralReason.of(event).orElse(null));
  }
}
