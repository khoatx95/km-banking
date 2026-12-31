package com.kbi.onboarding.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** What entering a status sends and which time limit it starts. */
final class StatusEntry {
  private StatusEntry() {}

  static Change of(Workflow workflow, List<Transition> transitions, Instant now) {
    Set<Step> commands = EnumSet.noneOf(Step.class);
    List<Timer> timers = new ArrayList<>();
    switch (workflow.status()) {
      case DRAFT -> timers.add(Timer.from(TimerKind.DRAFT_EXPIRY, now));
      case EKYC_PENDING -> commands.add(Step.EKYC);
      case SCREENING_PENDING -> screening(workflow, commands);
      case DECISION_PENDING -> commands.add(Step.DECISION);
      case IN_REVIEW -> commands.add(Step.REVIEW);
      case SIGNING_PENDING -> signing(workflow, commands);
      case PROVISIONING -> commands.add(Step.PROVISIONING);
      case COMPENSATING -> commands.add(Step.CREDENTIAL_DISABLE);
      default -> {
        // Manual recovery waits for an operator, and nothing follows a terminal status.
      }
    }
    limit(workflow.status()).ifPresent(kind -> timers.add(Timer.from(kind, now)));
    return new Change(workflow, transitions, commands, timers, null, null);
  }

  private static void signing(Workflow workflow, Set<Step> commands) {
    // With an acceptance step, the command waits for the customer (PRD-004 FR-010).
    if (!workflow.needsAcceptance()) {
      commands.add(Step.SIGNING);
    }
  }

  private static void screening(Workflow workflow, Set<Step> commands) {
    commands.add(Step.SCREENING);
    // The SIM owner check needs the verified identity number, so it runs next to screening.
    if (workflow.checks().phoneOwner() == null) {
      commands.add(Step.PHONE_OWNER);
    }
  }

  private static Optional<TimerKind> limit(ApplicationStatus status) {
    return switch (status) {
      case EKYC_PENDING, SCREENING_PENDING, DECISION_PENDING, PROVISIONING ->
          Optional.of(TimerKind.STEP_LIMIT);
      case SIGNING_PENDING -> Optional.of(TimerKind.SIGNING_LIMIT);
      default -> Optional.empty();
    };
  }
}
