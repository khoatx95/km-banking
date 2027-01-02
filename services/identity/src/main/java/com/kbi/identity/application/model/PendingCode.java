package com.kbi.identity.application.model;

import com.kbi.identity.domain.VerificationPurpose;
import java.util.UUID;

/** A code that still has to reach its phone. */
public record PendingCode(
    UUID verificationId, String phoneNumber, String code, VerificationPurpose purpose) {
  /** Never prints the number or the code. */
  @Override
  public String toString() {
    return "PendingCode[verificationId=" + verificationId + "]";
  }
}
