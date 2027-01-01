package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.OpenCommand;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.Commands;
import com.kbi.onboarding.application.port.out.Events;
import com.kbi.onboarding.application.port.out.RetentionRepository;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.ApplicationStatus;
import com.kbi.onboarding.domain.AuditFact;
import com.kbi.onboarding.domain.Change;
import com.kbi.onboarding.domain.Retention;
import com.kbi.onboarding.domain.RetrySchedule;
import com.kbi.onboarding.domain.Step;
import com.kbi.onboarding.domain.Terms;
import com.kbi.onboarding.domain.Timer;
import com.kbi.onboarding.domain.Transition;
import com.kbi.onboarding.domain.Workflow;
import com.kbi.onboarding.domain.WorkflowEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.DoubleSupplier;

/**
 * Writes what one event did in the current transaction: status, history, timers, commands, events
 * and the audit entry (PRD-001 FR-003).
 */
public class Changes {
  private final Store store;
  private final Outputs outputs;
  private final Terms terms;
  private final DoubleSupplier spread;

  /**
   * The storage of a change.
   *
   * @param workflows the applications
   * @param commands their commands
   * @param timers their timers
   * @param retention their record periods
   */
  public record Store(
      Workflows workflows, Commands commands, Timers timers, RetentionRepository retention) {}

  /**
   * What a change tells the others.
   *
   * @param events the commands and status changes
   * @param audit the audit entries
   * @param signals the counters
   */
  public record Outputs(Events events, AuditTrail audit, Signals signals) {}

  /** Creates the writer of changes; {@code spread} gives numbers from 0 to 1 for the jitter. */
  public Changes(Store store, Outputs outputs, Terms terms, DoubleSupplier spread) {
    this.store = store;
    this.outputs = outputs;
    this.terms = terms;
    this.spread = spread;
  }

  /** Writes the change that the actor caused. */
  void apply(Change change, String actor, Instant now) {
    Workflow after = change.workflow();
    UUID id = after.id();
    store.workflows().save(after, now);
    if (!change.transitions().isEmpty()) {
      left(change, now);
    } else if (change.answered() != null) {
      store.commands().close(id, change.answered(), now);
    }
    for (Timer timer : change.timers()) {
      store.timers().start(id, timer);
    }
    for (Step step : change.commands()) {
      send(after, step, now);
    }
    if (!change.transitions().isEmpty()) {
      record(after, change.transitions(), actor, now);
    }
  }

  /** Records an event that had no effect (FR-007). */
  void ignore(Workflow workflow, String event, String why, String actor, Instant now) {
    store.workflows().ignored(workflow, event, why, now);
    outputs
        .audit()
        .write(
            new AuditFact(actor, "event-ignored", "IGNORED", List.of(event, why), null),
            workflow.id());
  }

  /** Sends an open command again with its command ID. */
  void sendAgain(Workflow workflow, OpenCommand command, Instant now) {
    outputs
        .events()
        .command(workflow, command.step(), command.commandId(), workflow.termsToSign(terms));
    store
        .commands()
        .sent(
            command.commandId(),
            now.plus(RetrySchedule.after(command.sent() + 1, spread.getAsDouble())));
  }

  private void left(Change change, Instant now) {
    UUID id = change.workflow().id();
    store.commands().closeAll(id, now);
    store.timers().cancelAll(id);
    for (Transition transition : change.transitions()) {
      store.workflows().moved(id, transition, now);
    }
  }

  private void send(Workflow workflow, Step step, Instant now) {
    UUID commandId = UUID.randomUUID();
    Instant next = step.sentAgain() ? now.plus(RetrySchedule.after(1, spread.getAsDouble())) : null;
    store.commands().open(workflow.id(), new OpenCommand(commandId, step, 1, now), next);
    outputs.events().command(workflow, step, commandId, workflow.termsToSign(terms));
  }

  /** The status event, the record period, the counters and, last, the audit entries. */
  private void record(Workflow after, List<Transition> transitions, String actor, Instant now) {
    outputs.events().statusChanged(after);
    store
        .retention()
        .statusApplied(
            after.id(),
            Retention.endOf(after.status().name(), after.checks().decisionMade(), now).orElse(null),
            after.sequence());
    count(after.status(), transitions);
    for (Transition transition : transitions) {
      outputs
          .audit()
          .write(
              new AuditFact(
                  actor,
                  "status-changed",
                  transition.to().name(),
                  List.of(transition.event().code()),
                  null),
              after.id());
    }
  }

  private void count(ApplicationStatus reached, List<Transition> transitions) {
    if (reached.terminal()) {
      outputs.signals().finished(reached);
    }
    for (Transition transition : transitions) {
      if (transition.event() == WorkflowEvent.STEP_TIMED_OUT
          || transition.event() == WorkflowEvent.ATTEMPTS_EXHAUSTED) {
        outputs.signals().timedOut(transition.from());
      }
    }
  }
}
