package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.CodeSent;
import java.util.UUID;

/** Proving the phone number before an application exists (PRD-001 FR-016). */
public interface PhoneUseCase {
  /** Sends a one-time password to the number. */
  CodeSent sendCode(String phoneNumber);

  /** Checks the password the customer typed. */
  void confirmCode(UUID verificationId, String code);
}
