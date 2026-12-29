package com.kbi.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A single-use random value that a key signs.
 *
 * @param id identifies the challenge
 * @param applicationId the application it belongs to
 * @param purpose what it may be used for
 * @param value the random value in Base64 without padding, for URLs
 * @param expiresAt until when it can be used
 */
public record Challenge(
    UUID id, UUID applicationId, ChallengePurpose purpose, String value, Instant expiresAt) {
  /** How long a challenge can be answered. */
  public static final Duration LIFETIME = Duration.ofMinutes(5);
}
