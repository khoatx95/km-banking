package com.kbi.review.application.port.out;

import com.kbi.review.domain.CaseStatus;
import com.kbi.review.domain.Proposal;
import java.time.Instant;
import java.util.UUID;

/** The writes of one step on a case: who holds it, what is proposed and where it is. */
public interface CaseSteps {
  /** Gives the case to the reviewer. */
  void assigned(UUID caseId, String reviewer, Instant at);

  /** Ends the assignment of the case, when there is one. */
  void released(UUID caseId, Instant at);

  /** Stores the proposal. */
  void proposed(UUID caseId, Proposal proposal);

  /** Stores the answer of the second person to the open proposal. */
  void answered(UUID caseId, String confirmer, boolean agreed, Instant at);

  /** Changes the status. */
  void status(UUID caseId, CaseStatus status, Instant at);
}
