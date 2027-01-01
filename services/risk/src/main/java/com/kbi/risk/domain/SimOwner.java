package com.kbi.risk.domain;

/** Whether the phone number belongs to the applicant, as identity reports it. */
public enum SimOwner {
  /** The number belongs to the applicant. */
  MATCH,
  /** It belongs to somebody else. */
  MISMATCH,
  /** The operator could not say, or identity holds no result. */
  UNAVAILABLE
}
