package com.kbi.identity.domain;

/** The status of a recovery of credentials (PRD-005, state machine). */
public enum RecoveryStatus {
  STARTED,
  CHECKING,
  IN_REVIEW,
  WAITING,
  COMPLETED,
  REJECTED,
  EXPIRED,
  CANCELLED;

  /** Whether the recovery has ended. */
  public boolean terminal() {
    return this == COMPLETED || this == REJECTED || this == EXPIRED || this == CANCELLED;
  }
}
