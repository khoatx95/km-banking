package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StepRequest;
import java.util.UUID;

/** Registering the passkey through the identity service (PRD-001 FR-019). */
public interface PasskeyUseCase {
  /** The options that the device creates the passkey with, as the identity service gives them. */
  String options(UUID applicationId);

  /** Registers the passkey that the device created. */
  ApplicationView register(StepRequest request, String credential);
}
