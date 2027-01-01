package com.kbi.review.domain;

import java.util.List;

/** How urgent a case is (PRD-001 FR-032): a possible list match comes first. */
public enum Priority {
  /** A possible match on a list. */
  HIGH,
  /** Everything else. */
  NORMAL;

  /** The priority of a case from the reason codes of the risk decision. */
  public static Priority of(List<String> riskReasons) {
    return riskReasons.contains("screening-match") ? HIGH : NORMAL;
  }
}
