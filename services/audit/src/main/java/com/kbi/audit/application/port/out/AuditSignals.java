package com.kbi.audit.application.port.out;

import java.time.Duration;

/** What the operators are told (PRD-003 Rollout and Metrics). */
public interface AuditSignals {
  /** An event of a service was appended this long after it occurred. */
  void recorded(String service, Duration delay);

  /** How many services have a lost number and how many are silent. */
  void gaps(int lost, int silent);

  /** The chain or a signature differs. */
  void verificationFailed();

  /** How many erasures are not confirmed in time. */
  void erasuresOverdue(int count);
}
