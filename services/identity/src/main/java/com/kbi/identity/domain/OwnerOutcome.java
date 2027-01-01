package com.kbi.identity.domain;

/** Whether the phone number is registered to the applicant (PRD-001 FR-018). */
public enum OwnerOutcome {
  /** The operator has the number on this identity. */
  MATCH,
  /** The number belongs to someone else. */
  MISMATCH,
  /** The operator could not be asked. */
  UNAVAILABLE
}
