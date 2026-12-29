package com.kbi.identity.application.port.in;

import java.util.UUID;

/** Registers the customer's passkey (PRD-001 FR-019). */
public interface PasskeyUseCase {
  /** The creation options of the WebAuthn ceremony, as JSON. */
  String options(UUID applicationId);

  /** Verifies and stores the new passkey, inactive. */
  void register(UUID applicationId, String credential);
}
