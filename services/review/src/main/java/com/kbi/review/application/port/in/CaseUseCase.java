package com.kbi.review.application.port.in;

import com.kbi.review.domain.Outcome;
import com.kbi.review.domain.Reason;
import com.kbi.review.domain.ReviewCase;
import java.util.UUID;

/** What reviewers do with a case (PRD-001 FR-032 and FR-033). */
public interface CaseUseCase {
  /** Gives the case to the reviewer. */
  ReviewCase claim(UUID caseId, String reviewer);

  /** Puts the case back into the queue. */
  ReviewCase release(UUID caseId, String reviewer);

  /** Proposes an outcome with its reason. */
  ReviewCase propose(UUID caseId, String reviewer, Outcome outcome, Reason reason);

  /** Confirms the proposal of another person, or sends the case back. */
  ReviewCase answer(UUID caseId, String reviewer, boolean agreed);
}
