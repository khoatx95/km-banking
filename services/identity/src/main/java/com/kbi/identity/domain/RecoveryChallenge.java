package com.kbi.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** A single-use value that a key signs for one recovery (PRD-005 FR-007). */
public record RecoveryChallenge(
    UUID id, UUID recoveryId, Purpose purpose, String value, Instant expiresAt) {
  /** How long a challenge can be used. */
  public static final Duration LIFETIME = Duration.ofMinutes(5);

  /** What the signature over the challenge is for. */
  public enum Purpose {
    TOKEN,
    PASSKEY,
    CONFIRM,
    OBJECT
  }

  /** The text that a device key signs for a confirmation or an objection (SAD-005). */
  public static String signed(Purpose purpose, UUID recoveryId, String value) {
    return purpose.name() + ":" + recoveryId + ":" + value;
  }
}
