package com.kbi.onboarding.domain;

import java.util.Map;
import java.util.Optional;

/**
 * The only reasons the customer is told, from an allow-list, so that the status never reveals a
 * watchlist match, a fraud signal or a score (PRD-001 FR-008).
 */
public final class NeutralReason {
  private static final Map<WorkflowEvent, String> REASONS =
      Map.ofEntries(
          Map.entry(WorkflowEvent.RECAPTURE_REQUESTED, "CAPTURE_AGAIN"),
          Map.entry(WorkflowEvent.INFORMATION_REQUESTED, "INFORMATION_NEEDED"),
          Map.entry(WorkflowEvent.STEP_TIMED_OUT, "TRY_AGAIN"),
          Map.entry(WorkflowEvent.EKYC_FAILED, "NOT_APPROVED"),
          Map.entry(WorkflowEvent.RISK_REJECTED, "NOT_APPROVED"),
          Map.entry(WorkflowEvent.REVIEW_REJECTED, "NOT_APPROVED"),
          Map.entry(WorkflowEvent.DRAFT_EXPIRED, "EXPIRED"),
          Map.entry(WorkflowEvent.SIGNING_EXPIRED, "EXPIRED"),
          Map.entry(WorkflowEvent.CUSTOMER_CANCELLED, "CANCELLED"),
          Map.entry(WorkflowEvent.OPERATOR_ABANDONED, "NOT_COMPLETED"),
          Map.entry(WorkflowEvent.COMPENSATION_COMPLETED, "NOT_COMPLETED"));

  private NeutralReason() {}

  /** The reason code of a change to a status by the event, if the customer is told one. */
  public static Optional<String> of(WorkflowEvent event) {
    return Optional.ofNullable(REASONS.get(event));
  }
}
