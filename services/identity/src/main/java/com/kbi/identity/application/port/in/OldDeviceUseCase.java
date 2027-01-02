package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.OldDeviceChallenge;
import com.kbi.identity.application.model.Proof;
import com.kbi.identity.domain.RecoveryChallenge;
import java.util.UUID;

/** Confirming or objecting with an earlier credential (PRD-005 FR-016, FR-017). */
public interface OldDeviceUseCase {
  /** A challenge for an earlier device key or passkey. */
  OldDeviceChallenge challenge(UUID applicationId, RecoveryChallenge.Purpose purpose);

  /** Confirms the open recovery, which removes the wait and never a check. */
  void confirm(UUID applicationId, String requestKey, UUID challengeId, Proof proof);

  /** Records an objection to the open recovery. */
  void object(UUID applicationId, String requestKey, UUID challengeId, Proof proof);
}
