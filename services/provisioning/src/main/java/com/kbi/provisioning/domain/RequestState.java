package com.kbi.provisioning.domain;

/** How far the account of an application is. */
public enum RequestState {
  /** Asked for and not created yet. */
  OPEN,
  /** The account exists. */
  COMPLETED,
  /** Five tries failed; an operator must retry or abandon (PRD-001 FR-037). */
  EXHAUSTED,
  /** Onboarding asked to close the records, so nothing more is created. */
  CLOSING,
  /** The records are closed, or there were none. */
  CLOSED
}
