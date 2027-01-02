package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Objection;
import com.kbi.identity.domain.RecoveryStatus;
import java.time.Duration;

/** Counters of the recoveries (PRD-005 Rollout and Metrics). */
public interface RecoverySignals {
  /** Counts a start. */
  void started();

  /** Counts an end by its status. */
  void finished(RecoveryStatus status);

  /** Counts an objection by who raised it. */
  void objected(Objection.Source source);

  /** Records how long a status lasted. */
  void took(RecoveryStatus step, Duration duration);

  /** A number with two open accounts asked for a recovery, which gets none (DEC-046). */
  void twoAccounts();

  /** How many unfinished recoveries are overdue for erasure. */
  void overdue(long recoveries);
}
