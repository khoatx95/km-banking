package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.CodeSent;
import java.util.UUID;

/** Proves that the customer holds a phone number (PRD-001 FR-016). */
public interface PhoneUseCase {
  /** Sends a code; the answer is the same whether or not the number is known. */
  CodeSent send(String phoneNumber);

  /** Confirms the number with the code. */
  void confirm(UUID verificationId, String code);

  /** The customer of a confirmed verification. */
  UUID subjectOf(UUID verificationId);
}
