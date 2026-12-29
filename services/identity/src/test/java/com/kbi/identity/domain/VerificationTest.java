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
    return new Verification(UUID.randomUUID(), "hash", NOW.plusSeconds(180), failures, subject);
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
  void theRepeatedEntryOfConfirmedCodeStillSucceeds() {
    assertThatCode(() -> verification(0, UUID.randomUUID()).check("hash", NOW.plusSeconds(600)))
        .doesNotThrowAnyException();
  }
}
