package com.kbi.review.domain;

/** Where a case is. */
public enum CaseStatus {
  /** Waits for a proposal. */
  OPEN,
  /** Waits for a second person to confirm the proposal. */
  PROPOSED,
  /** Two people decided. */
  DECIDED,
  /** The application ended without a decision of this case. */
  CLOSED;

  /** Whether reviewers still work on the case. */
  public boolean waiting() {
    return this == OPEN || this == PROPOSED;
  }
}
