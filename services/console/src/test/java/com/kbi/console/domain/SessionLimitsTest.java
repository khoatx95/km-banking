package com.kbi.console.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SessionLimitsTest {
  private static final Instant AT = Instant.parse("2026-01-05T08:00:00Z");
  private final SessionLimits limits =
      new SessionLimits(Duration.ofMinutes(15), Duration.ofHours(8));

  @Test
  void endsWhenTheIdleTimeIsReached() {
    assertThat(limits.ended(AT, AT, AT.plus(Duration.ofMinutes(15).minusNanos(1)))).isFalse();
    assertThat(limits.ended(AT, AT, AT.plus(Duration.ofMinutes(15)))).isTrue();
  }

  @Test
  void endsEightHoursAfterTheAuthenticationWhateverTheActivity() {
    Instant late = AT.plus(Duration.ofHours(8));

    assertThat(limits.ended(AT, late.minusSeconds(1), late.minusNanos(1))).isFalse();
    assertThat(limits.ended(AT, late.minusSeconds(1), late)).isTrue();
  }

  @Test
  void refusesLimitsThatEndSessionsAtOnce() {
    for (Duration wrong : new Duration[] {Duration.ZERO, Duration.ofSeconds(-1)}) {
      assertThatThrownBy(() -> new SessionLimits(wrong, Duration.ofHours(8)))
          .isInstanceOf(IllegalArgumentException.class);
      assertThatThrownBy(() -> new SessionLimits(Duration.ofMinutes(15), wrong))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }
}
