package com.kbi.review.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One application that people decide about (PRD-001 FR-032 and FR-033). One reviewer holds it at a
 * time, and the person who confirms is never the one who proposed.
 *
 * @param caseId the case
 * @param applicationId the application
 * @param commandId the command of onboarding that the case answers
 * @param decisionId the risk decision behind it, when the command named one
 * @param priority how urgent it is
 * @param riskReasons why the rules sent it to people
 * @param status where it is
 * @param openedAt when it was opened
 * @param dueAt from when on it is late (NFR-009)
 * @param recovery what is known about the recovery; absent for a case about an application
 * @param assignee who holds it, when someone does
 * @param recovery what is known about the recovery; absent for a case about an application
 * @param proposal what is proposed or was confirmed
 */
public record ReviewCase(
    UUID caseId,
    UUID applicationId,
    UUID commandId,
    @Nullable UUID decisionId,
    Priority priority,
    List<String> riskReasons,
    CaseStatus status,
    Instant openedAt,
    Instant dueAt,
    @Nullable String assignee,
    @Nullable Proposal proposal,
    @Nullable RecoveryReview recovery) {
  /** The working time after which an undecided case is late. */
  public static final Duration LATE_AFTER = Duration.ofHours(4);

  /** The working time within which a case should be decided (NFR-009). */
  public static final Duration DECIDE_WITHIN = Duration.ofHours(8);

  /** Keeps an unchangeable copy of the reasons. */
  public ReviewCase {
    riskReasons = List.copyOf(riskReasons);
  }

  /** A new case. */
  public static ReviewCase open(
      UUID applicationId,
      UUID commandId,
      @Nullable UUID decisionId,
      List<String> riskReasons,
      Instant now) {
    return new ReviewCase(
        UUID.randomUUID(),
        applicationId,
        commandId,
        decisionId,
        Priority.of(riskReasons),
        riskReasons,
        CaseStatus.OPEN,
        now,
        WorkingTime.after(now, LATE_AFTER),
        null,
        null,
        null);
  }

  /** A new case about a recovery, with the neutral reasons for the review. */
  public static ReviewCase openRecovery(
      UUID applicationId,
      UUID commandId,
      RecoveryReview recovery,
      List<String> reasons,
      Instant now) {
    return new ReviewCase(
        UUID.randomUUID(),
        applicationId,
        commandId,
        null,
        Priority.of(reasons),
        reasons,
        CaseStatus.OPEN,
        now,
        WorkingTime.after(now, LATE_AFTER),
        null,
        null,
        recovery);
  }

  /** Whether a decision at {@code now} is within the working time that a case should take. */
  public boolean decidedInTime(Instant now) {
    return !now.isAfter(WorkingTime.after(openedAt, DECIDE_WITHIN));
  }

  /** Gives the case to the reviewer; who proposed cannot take it again. */
  public ReviewCase claim(String reviewer) {
    requireWaiting();
    if (proposedBy(reviewer)) {
      throw new RefusedException(Refusal.SAME_PERSON);
    }
    if (assignee != null && !assignee.equals(reviewer)) {
      throw new RefusedException(Refusal.ASSIGNED_TO_ANOTHER);
    }
    return with(status, reviewer, proposal);
  }

  /** Puts the case back into the queue. */
  public ReviewCase release(String reviewer) {
    requireHeldBy(reviewer);
    return with(status, null, proposal);
  }

  /** The reviewer who holds an open case proposes an outcome; the case waits for another. */
  public ReviewCase propose(String reviewer, Reason reason, Instant now) {
    requireHeldBy(reviewer);
    if (status != CaseStatus.OPEN) {
      throw new RefusedException(Refusal.WRONG_STATE);
    }
    return with(CaseStatus.PROPOSED, null, new Proposal(reason, reviewer, now));
  }

  /**
   * Another person confirms the proposal, which decides the case, or does not agree, which opens it
   * again.
   */
  public ReviewCase answer(String reviewer, boolean agreed) {
    requireWaiting();
    if (proposedBy(reviewer)) {
      throw new RefusedException(Refusal.SAME_PERSON);
    }
    requireHeldBy(reviewer);
    if (status != CaseStatus.PROPOSED) {
      throw new RefusedException(Refusal.WRONG_STATE);
    }
    return agreed ? with(CaseStatus.DECIDED, null, proposal) : with(CaseStatus.OPEN, null, null);
  }

  /** The reviewer may open the values of the applicant only while they hold the case. */
  public void requireHeldBy(String reviewer) {
    requireWaiting();
    if (!reviewer.equals(assignee)) {
      throw new RefusedException(Refusal.NOT_ASSIGNED);
    }
  }

  private void requireWaiting() {
    if (!status.waiting()) {
      throw new RefusedException(Refusal.WRONG_STATE);
    }
  }

  private boolean proposedBy(String reviewer) {
    return proposal != null && proposal.proposer().equals(reviewer);
  }

  private ReviewCase with(CaseStatus next, @Nullable String holder, @Nullable Proposal proposed) {
    return new ReviewCase(
        caseId,
        applicationId,
        commandId,
        decisionId,
        priority,
        riskReasons,
        next,
        openedAt,
        dueAt,
        holder,
        proposed,
        recovery);
  }
}
