package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.CodeSent;
import com.kbi.identity.domain.VerificationPurpose;
import java.util.UUID;

/** Proves that the customer holds a phone number (PRD-001 FR-016). */
public interface PhoneUseCase {
  /** Sends a code; the answer is the same whether or not the number is known. */
  CodeSent send(String phoneNumber, VerificationPurpose purpose);

  /** Confirms the number with the code; a verification of another purpose is unknown. */
  void confirm(UUID verificationId, String code, VerificationPurpose purpose);

  /** The customer of a confirmed verification for onboarding. */
  UUID subjectOf(UUID verificationId);
}
