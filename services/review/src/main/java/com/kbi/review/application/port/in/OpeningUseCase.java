package com.kbi.review.application.port.in;

import com.kbi.review.application.model.Content;
import com.kbi.review.application.model.Identity;
import java.util.UUID;

/** Opening a masked value or image; each opening is audited first (PRD-001 FR-034). */
public interface OpeningUseCase {
  /** The identity number, name and date of birth on the chip of the applicant's card. */
  Identity identity(UUID caseId, String reviewer);

  /** One file of the applicant. */
  Content file(UUID caseId, String reviewer, UUID fileId);
}
