package com.kbi.identity.application.port.in;

import com.kbi.identity.domain.Challenge;
import java.util.UUID;

/** Checks an authentication with the passkey and the device key (PRD-005 FR-022). */
public interface AuthenticationUseCase {
  /** A challenge that both keys sign. */
  Challenge authenticationChallenge(UUID applicationId);

  /** Whether both signatures over the challenge are of the active credentials. */
  boolean authenticate(UUID applicationId, UUID challengeId, String assertion, String signature);
}
