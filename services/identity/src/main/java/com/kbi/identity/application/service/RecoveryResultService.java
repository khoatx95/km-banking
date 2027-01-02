package com.kbi.identity.application.service;

import com.kbi.identity.application.model.Delivery;
import com.kbi.identity.application.port.in.RecoveryResultUseCase;
import com.kbi.identity.application.port.out.Inbox;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChecks;
import com.kbi.identity.application.port.out.RecoveryCommands;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.EkycOutcome;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.RecoveryWork;
import com.kbi.identity.domain.ReviewDecision;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Takes the results of ekyc and review, and the message that starts the wait (SAD-005). */
public class RecoveryResultService implements RecoveryResultUseCase {
  private static final String SERVICE = "identity";

  private final Ports ports;
  private final RecoveryChanges changes;
  private final Clock clock;

  /** What a result reads and writes. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Recoveries recoveries,
      RecoveryChecks checks,
      RecoveryCommands commands,
      RecoveryTimers timers) {}

  /** Creates it from its collaborators. */
  public RecoveryResultService(Ports ports, RecoveryChanges changes, Clock clock) {
    this.ports = ports;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  public void ekycChecked(
      Delivery delivery, UUID commandId, UUID recoveryId, EkycOutcome outcome, UUID checkId) {
    answered(
        delivery,
        recoveryId,
        recovery -> {
          Instant now = clock.instant();
          if (!ports.commands().isOpen(recoveryId, commandId, RecoveryWork.Step.EKYC_CHECK)) {
            changes.ignored(recovery, event(outcome), SERVICE, now);
            return;
          }
          ports.checks().ekycChecked(recoveryId, outcome, checkId);
          ports.commands().close(recoveryId, RecoveryWork.Step.EKYC_CHECK);
          changes.audit(recovery, SERVICE, "recovery-checked", outcome.name(), List.of());
          changes.settle(recovery, SERVICE, now);
        });
  }

  @Override
  public void reviewDecided(
      Delivery delivery, UUID commandId, UUID recoveryId, ReviewDecision decision) {
    answered(
        delivery,
        recoveryId,
        recovery -> {
          Instant now = clock.instant();
          if (!ports.commands().isOpen(recoveryId, commandId, RecoveryWork.Step.REVIEW)) {
            changes.ignored(recovery, event(decision), SERVICE, now);
            return;
          }
          Recovery reviewed = recovery.reviewed(decision);
          ports.recoveries().save(reviewed);
          ports.commands().close(recoveryId, RecoveryWork.Step.REVIEW);
          changes.audit(reviewed, SERVICE, "recovery-review-decided", decision.name(), List.of());
          changes.settle(reviewed, SERVICE, now);
        });
  }

  @Override
  public void waitTold(UUID recoveryId, Instant at) {
    ports
        .unitOfWork()
        .execute(() -> {
          changes
              .lock(recoveryId)
              .filter(recovery -> recovery.status() == RecoveryStatus.WAITING)
              // The first accepted message starts the wait; a later one changes nothing (FR-025).
              .filter(recovery ->
                  !ports.timers().running(recoveryId, RecoveryWork.TimerKind.REPLACEMENT))
              .ifPresent(recovery -> {
                ports
                    .timers()
                    .start(
                        recoveryId, RecoveryWork.TimerKind.REPLACEMENT, at.plus(RecoveryWork.WAIT));
                changes.audit(recovery, SERVICE, "recovery-wait-started", "COMPLETED", List.of());
              });
          return true;
        });
  }

  private void answered(Delivery delivery, UUID recoveryId, Consumer<Recovery> effect) {
    ports
        .unitOfWork()
        .execute(() -> {
          if (ports.inbox().firstTime(delivery.eventId())) {
            changes.lock(recoveryId).ifPresent(effect);
          }
          return true;
        });
  }

  private static RecoveryEvent event(EkycOutcome outcome) {
    return switch (outcome) {
      case PASSED -> RecoveryEvent.CHECKS_PASSED;
      case INCONCLUSIVE -> RecoveryEvent.REVIEW_REQUIRED;
      case RECAPTURE -> RecoveryEvent.RECAPTURE_REQUESTED;
      case FAILED -> RecoveryEvent.CHECKS_FAILED;
    };
  }

  private static RecoveryEvent event(ReviewDecision decision) {
    return switch (decision) {
      case APPROVE -> RecoveryEvent.REVIEW_APPROVED;
      case REJECT -> RecoveryEvent.REVIEW_REJECTED;
      case MORE_INFORMATION -> RecoveryEvent.INFORMATION_REQUESTED;
    };
  }
}
