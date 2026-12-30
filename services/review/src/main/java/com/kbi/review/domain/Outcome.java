package com.kbi.review.domain;

/** What reviewers decide about an application. */
public enum Outcome {
  /** The application goes on. */
  APPROVE,
  /** The application is refused. */
  REJECT,
  /** The applicant is asked to capture again. */
  MORE_INFORMATION
}
