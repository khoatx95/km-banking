package com.kbi.identity.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A code sent to a phone number.
 *
 * @param id identifies the verification
 * @param codeHash keyed hash of the code
 * @param expiresAt until when the code can be entered
 * @param failures wrong entries so far
 * @param subjectId the customer, once the code was confirmed
 * @param confirmedAt when the code was confirmed
 * @param purpose what the verification may be used for
 */
public record Verification(
    UUID id,
    String codeHash,
    Instant expiresAt,
    int failures,
    @Nullable UUID subjectId,
    @Nullable Instant confirmedAt,
    VerificationPurpose purpose) {

  /** The customer, for as long as the confirmation counts. */
  public UUID customer(Instant now) {
    requireProven(now);
    if (subjectId == null) {
      throw new RefusedException(Refusal.NOT_VERIFIED);
    }
    return subjectId;
  }

  /** Refuses a number that was not confirmed, or too long ago. */
  public void requireProven(Instant now) {
    if (confirmedAt == null || !now.isBefore(confirmedAt.plus(OtpPolicy.PROOF_LIFETIME))) {
      throw new RefusedException(Refusal.NOT_VERIFIED);
    }
  }

  /** Refuses an entry that does not confirm the number. */
  public void check(String enteredHash, Instant now) {
    if (confirmedAt == null && (!now.isBefore(expiresAt) || failures >= OtpPolicy.MAX_FAILURES)) {
      throw new RefusedException(Refusal.CODE_EXPIRED);
    }
    boolean same =
        MessageDigest.isEqual(
            codeHash.getBytes(StandardCharsets.UTF_8),
            enteredHash.getBytes(StandardCharsets.UTF_8));
    if (!same) {
      throw new RefusedException(Refusal.CODE_WRONG);
    }
  }
}
