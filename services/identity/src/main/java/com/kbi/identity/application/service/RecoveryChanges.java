package com.kbi.identity.application.service;

import com.kbi.identity.application.model.OpenRecoveryCommand;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChecks;
import com.kbi.identity.application.port.out.RecoveryCommands;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.CheckResults;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryRules;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.RecoveryTable;
import com.kbi.identity.domain.RecoveryWork;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import com.kbi.identity.domain.Suspension;
import com.kbi.identity.domain.SuspensionCause;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The one writer of the status of a recovery: it applies a transition of PRD-005 and writes its
 * timers, commands, suspension, event and audit entry in the transaction of the caller.
 */
public class RecoveryChanges {
  private static final String COMMANDED = "recovery-status-changed";

  private final Store store;
  private final Work work;
  private final Outputs outputs;

  /** The rows of a recovery and of its customer. */
  public record Store(
      Recoveries recoveries,
      RecoveryCredentials credentials,
      RecoveryChecks checks,
      Subjects subjects,
      Suspensions suspensions) {}

  /** What is still to do for a recovery. */
  public record Work(RecoveryCommands commands, RecoveryTimers timers) {}

  /** Who is told. */
  public record Outputs(RecoveryEvents events, AuditTrail audit, RecoverySignals signals) {}

  /** Creates it from its collaborators. */
  public RecoveryChanges(Store store, Work work, Outputs outputs) {
    this.store = store;
    this.work = work;
    this.outputs = outputs;
  }

  /** The recovery, read again after the lock of its customer: every change starts here. */
  Optional<Recovery> lock(UUID recoveryId) {
    return store
        .recoveries()
        .find(recoveryId)
        .flatMap(found -> {
          store.subjects().lock(found.subjectId());
          return store.recoveries().find(recoveryId);
        });
  }

  /** A later suspension by the customer or support cancels a confirmation (SAD-005). */
  boolean confirmed(Recovery recovery) {
    Instant at = recovery.confirmedAt();
    return at != null && !store.suspensions().suspendedByOwnerSince(recovery.applicationId(), at);
  }

  Recovery apply(Recovery before, RecoveryEvent event, String actor, Instant now) {
    RecoveryStatus next =
        RecoveryTable.next(before.status(), event)
            .orElseThrow(() -> new RefusedException(Refusal.NOT_ALLOWED_NOW));
    Recovery after = before.moved(next, now);
    work.commands().closeAll(before.id());
    work.timers().cancelAll(before.id());
    store.recoveries().save(after);
    store.recoveries().history(before, event, next, now);
    enter(after, now);
    outputs.events().statusChanged(after);
    audit(after, actor, COMMANDED, next.name(), List.of(event.code()));
    outputs.signals().took(before.status(), Duration.between(before.state().since(), now));
    if (next.terminal()) {
      outputs.signals().finished(next);
    }
    return after;
  }

  /**
   * Applies what the stored facts allow. An event that replaces the credentials only makes the
   * replacement due: it is applied by {@link ReplacementService} alone.
   */
  Recovery settle(Recovery recovery, String actor, Instant now) {
    Optional<RecoveryEvent> event =
        RecoveryRules.decide(recovery, store.checks().results(recovery.id()), confirmed(recovery));
    if (event.isEmpty()) {
      return recovery;
    }
    if (!event.get().replaces()) {
      return apply(recovery, event.get(), actor, now);
    }
    work.timers().cancel(recovery.id(), RecoveryWork.TimerKind.CHECK_LIMIT);
    work.timers().start(recovery.id(), RecoveryWork.TimerKind.REPLACEMENT, now);
    return recovery;
  }

  /** Records a result that no longer has an effect. */
  void ignored(Recovery recovery, RecoveryEvent event, String actor, Instant now) {
    store.recoveries().history(recovery, event, null, now);
    audit(recovery, actor, "recovery-event-ignored", "IGNORED", List.of(event.code()));
  }

  void audit(Recovery recovery, String actor, String action, String outcome, List<String> reasons) {
    outputs
        .audit()
        .write(
            new AuditFact(actor, action, outcome, reasons, recovery.id().toString()),
            recovery.applicationId());
  }

  /** Opens the command of the step and sends it. */
  void send(Recovery recovery, RecoveryWork.Step step, Instant now) {
    // The worker asks the telecom operator itself, at once.
    boolean asked = step == RecoveryWork.Step.OWNER_CHECK;
    var command = new OpenRecoveryCommand(UUID.randomUUID(), step, asked ? 0 : 1);
    Instant next = asked ? now : now.plus(RecoveryWork.resendAfter(1));
    work.commands().open(recovery.id(), command, next);
    publish(recovery, command);
  }

  void sendAgain(Recovery recovery, OpenRecoveryCommand command, Instant now) {
    publish(recovery, command);
    work.commands()
        .sent(command.commandId(), now.plus(RecoveryWork.resendAfter(command.sent() + 1)));
  }

  private void publish(Recovery recovery, OpenRecoveryCommand command) {
    if (command.step() == RecoveryWork.Step.EKYC_CHECK) {
      outputs.events().checkRequested(recovery, command.commandId());
    } else if (command.step() == RecoveryWork.Step.REVIEW) {
      CheckResults results = store.checks().results(recovery.id());
      outputs
          .events()
          .reviewRequested(
              recovery,
              command.commandId(),
              Objects.requireNonNull(results.checkId(), "check"),
              RecoveryRules.reviewReasons(recovery, results));
    }
  }

  /** What reaching a status brings with it (PRD-005 FR-016, FR-021, FR-027). */
  private void enter(Recovery recovery, Instant now) {
    UUID id = recovery.id();
    switch (recovery.status()) {
      case STARTED ->
          work.timers()
              .start(id, RecoveryWork.TimerKind.START_EXPIRY, now.plus(RecoveryWork.STEP_LIMIT));
      case CHECKING -> {
        store.checks().submitted(id, recovery.version());
        send(recovery, RecoveryWork.Step.EKYC_CHECK, now);
        send(recovery, RecoveryWork.Step.OWNER_CHECK, now);
        work.timers()
            .start(id, RecoveryWork.TimerKind.CHECK_LIMIT, now.plus(RecoveryWork.STEP_LIMIT));
      }
      case IN_REVIEW -> send(recovery, RecoveryWork.Step.REVIEW, now);
      case WAITING ->
          store
              .suspensions()
              .add(
                  new Suspension(
                      recovery.applicationId(),
                      SuspensionCause.RECOVERY,
                      "identity",
                      "recovery-wait"),
                  now);
      case REJECTED, EXPIRED, CANCELLED -> {
        // The new key and passkey go; a suspension by the customer or support stays.
        store.credentials().forget(id);
        store.suspensions().end(recovery.applicationId(), SuspensionCause.RECOVERY, now);
      }
      default -> {
        // Completed: the replacement did the work in this transaction.
      }
    }
  }
}
