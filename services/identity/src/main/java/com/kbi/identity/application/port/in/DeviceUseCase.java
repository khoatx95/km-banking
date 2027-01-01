package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.domain.Challenge;
import java.util.UUID;

/** Binds applications to devices and issues step tokens (PRD-001 FR-017). */
public interface DeviceUseCase {
  /** Binds the application to the device key, unless it is bound to another. */
  void bind(UUID applicationId, UUID subjectId, String deviceKey);

  /** A new challenge for the bound device. */
  Challenge challenge(UUID applicationId);

  /** A step token for the signature of the challenge with the bound key. */
  StepToken stepToken(UUID applicationId, UUID challengeId, String signature);
}
