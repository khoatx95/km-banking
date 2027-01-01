package com.kbi.risk.domain;

import java.util.List;
import java.util.UUID;

/**
 * What the screening found, as risk read it (PRD-001 FR-030).
 *
 * @param checkId the check
 * @param hit whether anything matched
 * @param reasonCodes the kinds of match
 */
public record ScreeningFacts(UUID checkId, boolean hit, List<String> reasonCodes) {
  /** Keeps an unchangeable copy of the codes. */
  public ScreeningFacts {
    reasonCodes = List.copyOf(reasonCodes);
  }
}
