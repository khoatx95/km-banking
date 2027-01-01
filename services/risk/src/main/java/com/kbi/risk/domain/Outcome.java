package com.kbi.risk.domain;

/** What the rules decide (PRD-001 FR-029). */
public enum Outcome {
  /** The application goes on to signing. */
  APPROVE,
  /** Two people of the bank decide. */
  REVIEW,
  /** The application is rejected. */
  REJECT
}
