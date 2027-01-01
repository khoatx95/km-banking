package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Passkey;
import java.util.Optional;
import java.util.UUID;

/** The WebAuthn registration ceremony with user verification. */
public interface PasskeyCeremony {
  /** The creation options, as the JSON a browser takes. */
  String options(UUID subjectId, String challenge);

  /** The passkey, when the answer passes every check of the ceremony. */
  Optional<Passkey> verify(String credential, String challenge);
}
