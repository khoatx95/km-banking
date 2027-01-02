package com.kbi.onboarding.application.port.out;

import java.util.UUID;

/** The phone verifications that started an application; each starts only one (DEC-043). */
public interface PhoneProofs {
  /** Whether the verification already started an application. */
  boolean spent(UUID verificationId);

  /** Records the application that the verification started. */
  void spend(UUID verificationId, UUID applicationId);
}
