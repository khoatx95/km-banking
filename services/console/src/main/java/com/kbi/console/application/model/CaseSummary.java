package com.kbi.console.application.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A review case as review lists it.
 *
 * @param caseId the case
 * @param applicationId its application
 * @param type ONBOARDING, or RECOVERY of a customer's credentials
 * @param priority HIGH or NORMAL
 * @param status OPEN, PROPOSED, DECIDED or CLOSED
 * @param openedAt when it was opened
 * @param dueAt from when on it is late
 * @param riskReasons why it is reviewed, in codes
 * @param assigned whether someone holds it
 * @param mine whether the person looking holds it
 * @param proposal the proposed outcome, if there is one
 * @param objection the objection to a recovery, if there is one
 */
public record CaseSummary(
    UUID caseId,
    UUID applicationId,
    String type,
    String priority,
    String status,
    Instant openedAt,
    Instant dueAt,
    List<String> riskReasons,
    boolean assigned,
    boolean mine,
    @Nullable Proposed proposal,
    @Nullable Objection objection) {
  /** Keeps an unchangeable copy of the reasons. */
  public CaseSummary {
    riskReasons = List.copyOf(riskReasons);
  }

  /** Whether the case is about a recovery (PRD-005 FR-018). */
  public boolean recovery() {
    return "RECOVERY".equals(type);
  }

  /** Whether the case is late at the time. */
  public boolean late(Instant now) {
    return !now.isBefore(dueAt);
  }
}
