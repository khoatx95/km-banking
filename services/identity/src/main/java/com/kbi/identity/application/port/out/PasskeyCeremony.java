package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Passkey;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/** The WebAuthn ceremonies with user verification. */
public interface PasskeyCeremony {
  /** The creation options, as the JSON a browser takes. */
  String options(UUID subjectId, String challenge);

  /** The passkey, when the answer passes every check of the ceremony. */
  Optional<Passkey> verify(String credential, String challenge);

  /**
   * The signature counter of the authentication, when the assertion was made with the passkey over
   * the challenge, by this app and with user verification.
   */
  OptionalLong authenticated(Passkey passkey, String assertion, String challenge);
}
