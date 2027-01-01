package com.kbi.onboarding.domain;

import static com.kbi.onboarding.domain.ApplicationStatus.CANCELLED;
import static com.kbi.onboarding.domain.ApplicationStatus.COMPENSATING;
import static com.kbi.onboarding.domain.ApplicationStatus.COMPLETED;
import static com.kbi.onboarding.domain.ApplicationStatus.DECISION_PENDING;
import static com.kbi.onboarding.domain.ApplicationStatus.DRAFT;
import static com.kbi.onboarding.domain.ApplicationStatus.EKYC_PENDING;
import static com.kbi.onboarding.domain.ApplicationStatus.EXPIRED;
import static com.kbi.onboarding.domain.ApplicationStatus.FAILED;
import static com.kbi.onboarding.domain.ApplicationStatus.IN_REVIEW;
import static com.kbi.onboarding.domain.ApplicationStatus.MANUAL_RECOVERY;
import static com.kbi.onboarding.domain.ApplicationStatus.PROVISIONING;
import static com.kbi.onboarding.domain.ApplicationStatus.REJECTED;
import static com.kbi.onboarding.domain.ApplicationStatus.SCREENING_PENDING;
import static com.kbi.onboarding.domain.ApplicationStatus.SIGNING_PENDING;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The transitions of one workflow version. A release that changes the flow adds a table and keeps
 * the earlier ones, so that an open application finishes with the steps it started with (PRD-001
 * FR-011).
 */
public final class TransitionTable {
  /** The first version: the signature is asked for as soon as the application is approved. */
  public static final int FIRST = 1;

  /**
   * The version in which the customer accepts the terms before they are signed (PRD-004 FR-010). It
   * has the statuses and transitions of the first; {@link WorkflowEngine} holds what differs.
   */
  public static final int TERMS_ACCEPTANCE = 2;

  private static final TransitionTable ROWS_OF_BOTH = new TransitionTable(versionOne());

  private final Map<ApplicationStatus, Map<WorkflowEvent, ApplicationStatus>> rows;

  private TransitionTable(List<Row> list) {
    rows = new EnumMap<>(ApplicationStatus.class);
    for (Row row : list) {
      rows.computeIfAbsent(row.from(), from -> new EnumMap<>(WorkflowEvent.class))
          .put(row.event(), row.to());
    }
  }

  /** The table of the version. */
  public static TransitionTable forVersion(int version) {
    if (version != FIRST && version != TERMS_ACCEPTANCE) {
      throw new IllegalStateException("no transition table for workflow version " + version);
    }
    return ROWS_OF_BOTH;
  }

  /** The status the event leads to, if it applies in the status. */
  public Optional<ApplicationStatus> next(ApplicationStatus from, WorkflowEvent event) {
    return Optional.ofNullable(rows.getOrDefault(from, Map.of()).get(event));
  }

  private record Row(ApplicationStatus from, WorkflowEvent event, ApplicationStatus to) {}

  private static Row row(ApplicationStatus from, WorkflowEvent event, ApplicationStatus to) {
    return new Row(from, event, to);
  }

  private static List<Row> versionOne() {
    return List.of(
        row(DRAFT, WorkflowEvent.APPLICATION_SUBMITTED, EKYC_PENDING),
        row(DRAFT, WorkflowEvent.DRAFT_EXPIRED, EXPIRED),
        row(DRAFT, WorkflowEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(EKYC_PENDING, WorkflowEvent.EKYC_COMPLETED, SCREENING_PENDING),
        row(EKYC_PENDING, WorkflowEvent.RECAPTURE_REQUESTED, DRAFT),
        row(EKYC_PENDING, WorkflowEvent.EKYC_FAILED, REJECTED),
        row(EKYC_PENDING, WorkflowEvent.STEP_TIMED_OUT, DRAFT),
        row(EKYC_PENDING, WorkflowEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(SCREENING_PENDING, WorkflowEvent.SCREENING_COMPLETED, DECISION_PENDING),
        row(SCREENING_PENDING, WorkflowEvent.STEP_TIMED_OUT, DRAFT),
        row(SCREENING_PENDING, WorkflowEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(DECISION_PENDING, WorkflowEvent.RISK_APPROVED, SIGNING_PENDING),
        row(DECISION_PENDING, WorkflowEvent.RISK_APPROVED_ALREADY_SIGNED, PROVISIONING),
        row(DECISION_PENDING, WorkflowEvent.REVIEW_REQUIRED, IN_REVIEW),
        row(DECISION_PENDING, WorkflowEvent.RISK_REJECTED, REJECTED),
        row(DECISION_PENDING, WorkflowEvent.STEP_TIMED_OUT, DRAFT),
        row(DECISION_PENDING, WorkflowEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(IN_REVIEW, WorkflowEvent.REVIEW_APPROVED, SIGNING_PENDING),
        row(IN_REVIEW, WorkflowEvent.REVIEW_APPROVED_ALREADY_SIGNED, PROVISIONING),
        row(IN_REVIEW, WorkflowEvent.REVIEW_REJECTED, REJECTED),
        row(IN_REVIEW, WorkflowEvent.INFORMATION_REQUESTED, DRAFT),
        row(IN_REVIEW, WorkflowEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(SIGNING_PENDING, WorkflowEvent.TERMS_SIGNED, PROVISIONING),
        row(SIGNING_PENDING, WorkflowEvent.SIGNING_EXPIRED, EXPIRED),
        row(SIGNING_PENDING, WorkflowEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(PROVISIONING, WorkflowEvent.ACCOUNT_CREATED, COMPLETED),
        row(PROVISIONING, WorkflowEvent.SCREENING_OUTDATED, SCREENING_PENDING),
        row(PROVISIONING, WorkflowEvent.ATTEMPTS_EXHAUSTED, MANUAL_RECOVERY),
        row(MANUAL_RECOVERY, WorkflowEvent.OPERATOR_RETRIED, PROVISIONING),
        row(MANUAL_RECOVERY, WorkflowEvent.OPERATOR_ABANDONED, COMPENSATING),
        row(COMPENSATING, WorkflowEvent.COMPENSATION_COMPLETED, FAILED));
  }
}
