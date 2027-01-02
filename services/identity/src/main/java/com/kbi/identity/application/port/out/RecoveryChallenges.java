package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.RecoveryChallenge;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Single-use challenges of the recoveries. */
public interface RecoveryChallenges {
  /** Stores a new challenge. */
  void add(RecoveryChallenge challenge);

  /** The value of the challenge, which counts once. */
  Optional<String> use(
      UUID challengeId, UUID recoveryId, RecoveryChallenge.Purpose purpose, Instant now);

  /** The value of the newest challenge of the purpose, which counts once. */
  Optional<String> useLatest(UUID recoveryId, RecoveryChallenge.Purpose purpose, Instant now);
}
