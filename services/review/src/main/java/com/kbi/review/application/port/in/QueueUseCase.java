package com.kbi.review.application.port.in;

import com.kbi.review.application.model.CaseDetails;
import com.kbi.review.application.model.QueuePage;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What reviewers look at (PRD-001 FR-032). */
public interface QueueUseCase {
  /** One page of the waiting cases, the most urgent and the oldest first. */
  QueuePage queue(@Nullable UUID after, int limit);

  /** A case with what was found about its application, without the values of the applicant. */
  CaseDetails details(UUID caseId);
}
