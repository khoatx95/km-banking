package com.kbi.identity.application.service;

import com.kbi.identity.application.model.OpenRecoveryCommand;
import com.kbi.identity.application.model.OwnerCheckTask;
import com.kbi.identity.application.model.Subscriber;
import com.kbi.identity.application.port.in.RecoveryDueUseCase;
import com.kbi.identity.application.port.out.CustomerDataGateway;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChecks;
import com.kbi.identity.application.port.out.RecoveryCommands;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.SimOwnerGateway;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.OwnerOutcome;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.RecoveryWork;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Fires the due timers, sends the due commands and asks the telecom operator. */
public class RecoveryDueService implements RecoveryDueUseCase {
  private static final String SERVICE = "identity";
  private static final int LIMIT = 1000;

  private final Ports ports;
  private final Asking asking;
  private final RecoveryChanges changes;
  private final ReplacementService replacement;
  private final boolean replacing;

  /** What is due. */
  public record Ports(
      UnitOfWork unitOfWork, RecoveryTimers timers, RecoveryCommands commands, Clock clock) {}

  /** What the SIM owner check needs. */
  public record Asking(
      Recoveries recoveries,
      RecoveryChecks checks,
      Subjects subjects,
      CustomerDataGateway customerData,
      SimOwnerGateway operator) {}

  /**
   * Creates the jobs of the due work.
   *
   * @param replacing the feature flag: without it a due replacement waits (PRD-005 Rollout)
   */
  public RecoveryDueService(
      Ports ports,
      Asking asking,
      RecoveryChanges changes,
      ReplacementService replacement,
      boolean replacing) {
    this.ports = ports;
    this.asking = asking;
    this.changes = changes;
    this.replacement = replacement;
    this.replacing = replacing;
  }

  @Override
  public int runDue() {
    Instant now = ports.clock().instant();
    int done = 0;
    while (done < LIMIT && ports.unitOfWork().execute(() -> one(now))) {
      done++;
    }
    return done;
  }

  @Override
  public int checkOwners() {
    int asked = 0;
    Optional<OwnerCheckTask> task = claim();
    while (asked < LIMIT && task.isPresent()) {
      ask(task.get());
      asked++;
      task = claim();
    }
    return asked;
  }

  private boolean one(Instant now) {
    Optional<UUID> claimed = ports.timers().claimDue(now, replacing);
    claimed.flatMap(changes::lock).ifPresent(recovery -> run(recovery, now));
    return claimed.isPresent();
  }

  private void run(Recovery recovery, Instant now) {
    Optional<RecoveryWork.TimerKind> timer =
        ports.timers().due(recovery.id(), now).stream()
            .filter(kind -> replacing || kind != RecoveryWork.TimerKind.REPLACEMENT)
            .findFirst();
    if (timer.isEmpty()) {
      for (OpenRecoveryCommand command : ports.commands().due(recovery.id(), now)) {
        changes.sendAgain(recovery, command, now);
      }
      return;
    }
    fire(recovery, timer.get(), now);
  }

  private void fire(Recovery recovery, RecoveryWork.TimerKind timer, Instant now) {
    ports.timers().cancel(recovery.id(), timer);
    if (timer == RecoveryWork.TimerKind.REPLACEMENT) {
      replacement.run(recovery, now);
    } else if (timer == RecoveryWork.TimerKind.START_EXPIRY
        && recovery.status() == RecoveryStatus.STARTED) {
      changes.apply(recovery, RecoveryEvent.START_EXPIRED, SERVICE, now);
    } else if (timer == RecoveryWork.TimerKind.CHECK_LIMIT
        && recovery.status() == RecoveryStatus.CHECKING) {
      changes.apply(recovery, RecoveryEvent.STEP_TIMED_OUT, SERVICE, now);
    }
  }

  private Optional<OwnerCheckTask> claim() {
    return ports
        .unitOfWork()
        .execute(() -> ports.commands().claimOwnerCheck(ports.clock().instant()));
  }

  /** The operator is asked outside a transaction (SAD-005 Check worker). */
  private void ask(OwnerCheckTask task) {
    var found = ports.unitOfWork().execute(() -> asking.recoveries().find(task.recoveryId()));
    if (found.isEmpty()) {
      return;
    }
    Recovery recovery = found.get();
    var number = asking.subjects().phoneNumber(recovery.subjectId());
    OwnerOutcome outcome;
    try {
      outcome =
          asking
              .customerData()
              .identity(recovery.applicationId())
              .flatMap(identity ->
                  number.map(phone ->
                      asking
                          .operator()
                          .check(
                              recovery.applicationId(),
                              task.commandId().toString(),
                              new Subscriber(
                                  phone, identity.identityNumber(), identity.fullName()))))
              .orElse(OwnerOutcome.UNAVAILABLE);
    } catch (RefusedException unreadable) {
      // Nobody was asked: the command comes due again (SAD-005 Retries).
      return;
    }
    answered(task, outcome);
  }

  private void answered(OwnerCheckTask task, OwnerOutcome outcome) {
    ports
        .unitOfWork()
        .execute(() -> {
          changes
              .lock(task.recoveryId())
              .filter(recovery ->
                  ports
                      .commands()
                      .isOpen(recovery.id(), task.commandId(), RecoveryWork.Step.OWNER_CHECK))
              .ifPresent(recovery -> {
                asking.checks().ownerChecked(recovery.id(), outcome);
                ports.commands().close(recovery.id(), RecoveryWork.Step.OWNER_CHECK);
                changes.audit(
                    recovery, SERVICE, "recovery-owner-checked", outcome.name(), List.of());
                changes.settle(recovery, SERVICE, ports.clock().instant());
              });
          return true;
        });
  }
}
