package com.kbi.identity.application.port.in;

import com.kbi.identity.domain.SupportReason;
import java.util.UUID;

/** Suspends credentials. No operation ends a suspension (PRD-005 FR-004). */
public interface SuspensionUseCase {
  /**
   * Suspends the credentials of the customer who verified the number for a recovery; refuses when
   * the number has no open account.
   */
  void suspendOwn(UUID verificationId, String requestKey);

  /**
   * Suspends the credentials of the customer of the number, for a person in support.
   *
   * @return false when the number has no open account
   */
  boolean suspendByNumber(String phoneNumber, SupportReason reason, String staff);
}
