package com.kbi.review.application.port.out;

import com.kbi.review.application.model.EkycFindings;
import com.kbi.review.application.model.RiskFindings;
import com.kbi.review.application.model.ScreeningFindings;
import java.util.Optional;
import java.util.UUID;

/** What the other checks found about an application; a check of another application is none. */
public interface Findings {
  /** The risk decision. */
  Optional<RiskFindings> risk(UUID applicationId, UUID decisionId);

  /** The eKYC check. */
  Optional<EkycFindings> ekyc(UUID applicationId, UUID checkId);

  /** The screening. */
  Optional<ScreeningFindings> screening(UUID applicationId, UUID checkId);
}
