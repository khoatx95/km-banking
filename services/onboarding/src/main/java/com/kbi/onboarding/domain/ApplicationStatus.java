package com.kbi.onboarding.domain;

/** The status of an application, as PRD-001 lists them. */
public enum ApplicationStatus {
  DRAFT,
  EKYC_PENDING,
  SCREENING_PENDING,
  DECISION_PENDING,
  IN_REVIEW,
  SIGNING_PENDING,
  PROVISIONING,
  MANUAL_RECOVERY,
  COMPENSATING,
  COMPLETED,
  REJECTED,
  EXPIRED,
  CANCELLED,
  FAILED;

  /** Whether nothing follows. */
  public boolean terminal() {
    return switch (this) {
      case COMPLETED, REJECTED, EXPIRED, CANCELLED, FAILED -> true;
      default -> false;
    };
  }
}
