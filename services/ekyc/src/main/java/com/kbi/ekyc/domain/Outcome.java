package com.kbi.ekyc.domain;

/** The result of a check (PRD-001 FR-025). A check that could not be done has no result at all. */
public enum Outcome {
  /** The capture passed. */
  PASSED,
  /** Something is not certain; the risk rules send it to review. */
  INCONCLUSIVE,
  /** The capture did not pass and the applicant may capture again. */
  RECAPTURE,
  /** The third capture did not pass. */
  FAILED
}
