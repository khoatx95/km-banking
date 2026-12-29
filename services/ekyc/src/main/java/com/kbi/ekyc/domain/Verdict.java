package com.kbi.ekyc.domain;

/** What one capture shows, before the number of captures is counted. */
public enum Verdict {
  /** Every check passed. */
  PASS,
  /** Nothing failed, and something is not certain. */
  INCONCLUSIVE,
  /** At least one check failed. */
  NOT_PASS
}
