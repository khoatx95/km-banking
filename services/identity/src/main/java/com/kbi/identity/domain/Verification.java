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
 */
public record Verification(
    UUID id, String codeHash, Instant expiresAt, int failures, @Nullable UUID subjectId) {

  /** Refuses an entry that does not confirm the number. */
  public void check(String enteredHash, Instant now) {
    if (subjectId == null && (!now.isBefore(expiresAt) || failures >= OtpPolicy.MAX_FAILURES)) {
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
