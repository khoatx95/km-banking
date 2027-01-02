package com.kbi.console.application.port.in;

import com.kbi.console.domain.SupportOutcome;
import com.kbi.console.domain.SupportReason;

/** What support does for a caller, by their phone number (PRD-005 FR-002, FR-017). */
public interface SupportUseCase {
  /** Suspends the credentials of the customer of the number. */
  SupportOutcome suspend(String sessionId, String phoneNumber, SupportReason reason);

  /** Records the objection of a caller to a recovery. */
  SupportOutcome object(String sessionId, String phoneNumber);
}
