package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.RecoveryWork;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The durable timers of the recoveries (PRD-005 FR-027). */
public interface RecoveryTimers {
  /** Sets the timer, or moves it. */
  void start(UUID recoveryId, RecoveryWork.TimerKind kind, Instant dueAt);

  /** Whether the timer is set. */
  boolean running(UUID recoveryId, RecoveryWork.TimerKind kind);

  /** Removes the timer. */
  void cancel(UUID recoveryId, RecoveryWork.TimerKind kind);

  /** Removes every timer of the recovery. */
  void cancelAll(UUID recoveryId);

  /** The timers of the recovery that are due. */
  List<RecoveryWork.TimerKind> due(UUID recoveryId, Instant now);

  /**
   * Locks the customer of a recovery with a due timer or command, and returns the recovery.
   *
   * @param replacing whether a due replacement counts; the feature flag stops it
   */
  Optional<UUID> claimDue(Instant now, boolean replacing);
}
