package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Challenge;
import com.kbi.identity.domain.ChallengePurpose;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Single-use challenges. */
public interface Challenges {
  /** Stores a new challenge. */
  void add(Challenge challenge);

  /** Uses the challenge, when it is open and not expired; at most one caller gets it. */
  Optional<Challenge> use(UUID challengeId, UUID applicationId, Instant now);

  /** Uses the newest open challenge of the purpose. */
  Optional<Challenge> useLatest(UUID applicationId, ChallengePurpose purpose, Instant now);
}
