package com.kbi.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class VerificationTest {
  private static final Instant NOW = Instant.parse("2026-12-29T08:00:00Z");

  private static Verification verification(int failures, @Nullable UUID subject) {
    return new Verification(
        UUID.randomUUID(),
        "hash",
        NOW.plusSeconds(180),
        failures,
        subject,
        subject == null ? null : NOW,
        VerificationPurpose.ONBOARDING);
  }

  private static Refusal refusal(Verification verification, String hash, Instant at) {
    try {
      verification.check(hash, at);
      return Refusal.UNKNOWN;
    } catch (RefusedException refused) {
      return refused.refusal();
    }
  }

  @Test
  void theRightCodeCountsOnlyWhileTheCodeLives() {
    assertThatCode(() -> verification(0, null).check("hash", NOW.plusSeconds(179)))
        .doesNotThrowAnyException();
    assertThat(refusal(verification(0, null), "hash", NOW.plusSeconds(180)))
        .isEqualTo(Refusal.CODE_EXPIRED);
  }

  @Test
  void theFifthWrongCodeEndsTheCode() {
    assertThat(refusal(verification(4, null), "other", NOW)).isEqualTo(Refusal.CODE_WRONG);
    assertThat(refusal(verification(5, null), "hash", NOW)).isEqualTo(Refusal.CODE_EXPIRED);
  }

  @Test
  void theConfirmedNumberCountsForThirtyMinutes() {
    UUID subject = UUID.randomUUID();
    Verification confirmed = verification(0, subject);

    assertThat(confirmed.customer(NOW.plusSeconds(1799))).isEqualTo(subject);
    assertThat(customerRefusal(confirmed, NOW.plusSeconds(1800))).isEqualTo(Refusal.NOT_VERIFIED);
    assertThat(customerRefusal(verification(0, null), NOW)).isEqualTo(Refusal.NOT_VERIFIED);
  }

  @Test
  void theConfirmedNumberOfNoCustomerProvesTheNumberOnly() {
    var confirmed =
        new Verification(
            UUID.randomUUID(),
            "hash",
            NOW.plusSeconds(180),
            0,
            null,
            NOW,
            VerificationPurpose.RECOVERY);

    assertThatCode(() -> confirmed.requireProven(NOW.plusSeconds(1799))).doesNotThrowAnyException();
    // A repeat of the right code stays accepted although the code itself has run out.
    assertThatCode(() -> confirmed.check("hash", NOW.plusSeconds(600))).doesNotThrowAnyException();
    assertThat(customerRefusal(confirmed, NOW)).isEqualTo(Refusal.NOT_VERIFIED);
  }

  private static Refusal customerRefusal(Verification verification, Instant at) {
    try {
      verification.customer(at);
      return Refusal.UNKNOWN;
    } catch (RefusedException refused) {
      return refused.refusal();
    }
  }

  @Test
  void theRepeatedEntryOfConfirmedCodeStillSucceeds() {
    assertThatCode(() -> verification(0, UUID.randomUUID()).check("hash", NOW.plusSeconds(600)))
        .doesNotThrowAnyException();
  }
}
