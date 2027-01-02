package com.kbi.identity.domain;

import java.util.Locale;

/** What moves a recovery from one status to another (PRD-005, state machine). */
public enum RecoveryEvent {
  EVIDENCE_SUBMITTED,
  START_EXPIRED,
  CUSTOMER_CANCELLED,
  CHECKS_PASSED,
  CHECKS_PASSED_WITH_EARLIER_CREDENTIAL,
  REVIEW_REQUIRED,
  CHECKS_FAILED,
  RECAPTURE_REQUESTED,
  STEP_TIMED_OUT,
  REVIEW_APPROVED,
  REVIEW_APPROVED_WITH_EARLIER_CREDENTIAL,
  OBJECTION_DISMISSED,
  INFORMATION_REQUESTED,
  REVIEW_REJECTED,
  WAIT_ENDED,
  OBJECTION_RECEIVED;

  /** The code of the event in audit entries. */
  public String code() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /** Whether the event puts the new credentials in force, which only the replacement does. */
  public boolean replaces() {
    return this == WAIT_ENDED
        || this == CHECKS_PASSED_WITH_EARLIER_CREDENTIAL
        || this == REVIEW_APPROVED_WITH_EARLIER_CREDENTIAL
        || this == OBJECTION_DISMISSED;
  }
}
