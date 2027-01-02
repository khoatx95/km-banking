package com.kbi.identity.application.port.in;

import java.util.UUID;

/** Registers the passkey of the new device (PRD-005 FR-009). */
public interface RecoveryPasskeyUseCase {
  /** The options of the new passkey. */
  String passkeyOptions(UUID recoveryId);

  /** Stores the new passkey apart from the one in force. */
  void registerPasskey(UUID recoveryId, String requestKey, String credential);
}
