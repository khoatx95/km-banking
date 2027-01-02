package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.RecoveryRecord;
import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.domain.RecoveryChallenge;
import java.util.UUID;

/** The token of the new device, and what document reads. */
public interface RecoveryAccessUseCase {
  /** A challenge that the new device signs for a token. */
  RecoveryChallenge challenge(UUID recoveryId);

  /** A token of this recovery for a signed challenge. */
  StepToken token(UUID recoveryId, UUID challengeId, String signature);

  /** What document needs to accept and serve its files. */
  RecoveryRecord find(UUID recoveryId);
}
