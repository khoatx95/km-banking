package com.kbi.screening.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One finished screening of one application (PRD-001 FR-026 to FR-028).
 *
 * @param checkId the check, which results and risk rules refer to
 * @param applicationId the application
 * @param commandId the command it answers; the same command gets the same result
 * @param checkedAt when the lists were searched
 * @param policyVersion the approved thresholds that were applied
 * @param lists the lists that were searched
 * @param matches what was found
 */
public record Screening(
    UUID checkId,
    UUID applicationId,
    UUID commandId,
    Instant checkedAt,
    String policyVersion,
    List<ListVersion> lists,
    List<PossibleMatch> matches) {
  /** Keeps unchangeable copies. */
  public Screening {
    lists = List.copyOf(lists);
    matches = List.copyOf(matches);
  }

  /** CLEAR only when nothing at all was found. */
  public Outcome outcome() {
    return matches.isEmpty() ? Outcome.CLEAR : Outcome.HIT;
  }

  /** The neutral codes of what was found, each once. */
  public List<String> reasonCodes() {
    return matches.stream().map(match -> match.source().reasonCode()).distinct().sorted().toList();
  }
}
