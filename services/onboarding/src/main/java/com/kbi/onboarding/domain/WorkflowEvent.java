package com.kbi.onboarding.domain;

import java.util.Locale;

/** What can happen to an application, under the names of PRD-001. */
public enum WorkflowEvent {
  APPLICATION_SUBMITTED,
  DRAFT_EXPIRED,
  CUSTOMER_CANCELLED,
  EKYC_COMPLETED,
  RECAPTURE_REQUESTED,
  EKYC_FAILED,
  STEP_TIMED_OUT,
  SCREENING_COMPLETED,
  RISK_APPROVED,
  RISK_APPROVED_ALREADY_SIGNED,
  REVIEW_REQUIRED,
  RISK_REJECTED,
  REVIEW_APPROVED,
  REVIEW_APPROVED_ALREADY_SIGNED,
  REVIEW_REJECTED,
  INFORMATION_REQUESTED,
  TERMS_SIGNED,
  SIGNING_EXPIRED,
  ACCOUNT_CREATED,
  SCREENING_OUTDATED,
  ATTEMPTS_EXHAUSTED,
  OPERATOR_RETRIED,
  OPERATOR_ABANDONED,
  COMPENSATION_COMPLETED;

  /** The name in PRD-001, such as {@code ekyc-completed}. */
  public String code() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }
}
