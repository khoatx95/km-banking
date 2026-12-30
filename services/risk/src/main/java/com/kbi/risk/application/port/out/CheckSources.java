package com.kbi.risk.application.port.out;

import com.kbi.risk.domain.EkycFacts;
import com.kbi.risk.domain.ScreeningFacts;
import com.kbi.risk.domain.SimOwner;
import java.util.Optional;
import java.util.UUID;

/**
 * The results that a decision reads from their owners (PRD-001 FR-030). Each call refuses when the
 * owner cannot be used now.
 */
public interface CheckSources {
  /** The eKYC check; empty when there is none of that application. */
  Optional<EkycFacts> ekyc(UUID applicationId, UUID checkId);

  /** The screening; empty when there is none of that application. */
  Optional<ScreeningFacts> screening(UUID applicationId, UUID checkId);

  /** The number owner check of the application. */
  SimOwner simOwner(UUID applicationId);
}
