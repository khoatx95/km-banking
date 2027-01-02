package com.kbi.console.application.port.out;

import com.kbi.console.domain.SupportOutcome;
import com.kbi.console.domain.SupportReason;

/** The operations of identity for support, with the token of the person. */
public interface CredentialSupport {
  /** Suspends the credentials of the customer of the number. */
  SupportOutcome suspend(String token, String phoneNumber, SupportReason reason);

  /** Records the objection of a caller. */
  SupportOutcome object(String token, String phoneNumber);
}
