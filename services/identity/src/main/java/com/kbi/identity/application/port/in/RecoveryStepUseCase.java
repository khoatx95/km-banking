package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.RecoveryView;
import java.util.UUID;

/** The steps of the new device (PRD-005 FR-009, FR-010, FR-019). */
public interface RecoveryStepUseCase {
  /** Records the consent to the processing of the captures. */
  RecoveryView consent(UUID recoveryId, String requestKey, String textVersion);

  /** Starts the checks. */
  RecoveryView submit(UUID recoveryId, String requestKey);

  /** Ends the recovery at the customer's word. */
  RecoveryView cancel(UUID recoveryId, String requestKey);

  /** Where the recovery is and what to do next. */
  RecoveryView status(UUID recoveryId);
}
