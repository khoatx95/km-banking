package com.kbi.review.adapter.in.web;

import com.kbi.review.domain.Proposal;
import com.kbi.review.domain.RecoveryReview;
import com.kbi.review.domain.ReviewCase;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A case as reviewers see it in the queue and after their steps; no data of the applicant. */
record CaseResponse(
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
    @Nullable Objected objection) {
  /** The objection to a recovery, which a reviewer weighs. */
  record Objected(String source, Instant at, boolean duringWait, @Nullable String staff) {
    static @Nullable Objected of(@Nullable RecoveryReview recovery) {
      var objection = recovery == null ? null : recovery.objection();
      return objection == null
          ? null
          : new Objected(
              objection.source().name(), objection.at(), objection.duringWait(), objection.staff());
    }
  }

  /** What is proposed; {@code byMe} says that another person must confirm. */
  record Proposed(String outcome, String reason, boolean byMe, Instant proposedAt) {
    static @Nullable Proposed of(@Nullable Proposal proposal, String reviewer) {
      return proposal == null
          ? null
          : new Proposed(
              proposal.reason().outcome().name(),
              proposal.reason().code(),
              proposal.proposer().equals(reviewer),
              proposal.proposedAt());
    }
  }

  static CaseResponse of(ReviewCase found, String reviewer) {
    return new CaseResponse(
        found.caseId(),
        found.applicationId(),
        found.recovery() == null ? "ONBOARDING" : "RECOVERY",
        found.priority().name(),
        found.status().name(),
        found.openedAt(),
        found.dueAt(),
        found.riskReasons(),
        found.assignee() != null,
        reviewer.equals(found.assignee()),
        Proposed.of(found.proposal(), reviewer),
        Objected.of(found.recovery()));
  }
}
