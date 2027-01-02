package com.kbi.ekyc.application.port.out;

import com.kbi.ekyc.domain.EkycCheck;
import java.util.Optional;
import java.util.UUID;

/** The stored checks. */
public interface Checks {
  /** Stores the check. A check with evidence counts as a capture. */
  void save(EkycCheck check);

  /** The check with the ID. */
  Optional<EkycCheck> find(UUID checkId);

  /** The check that answered the command of the application. */
  Optional<EkycCheck> answering(UUID applicationId, UUID commandId);

  /** How many captures of the application did not pass in onboarding. */
  int failedCaptures(UUID applicationId);

  /** How many captures of the recovery did not pass. */
  int failedRecoveryCaptures(UUID recoveryId);
}
