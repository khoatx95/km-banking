package com.kbi.provisioning.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RetentionTest {
  private static final Instant AT = Instant.parse("2026-12-29T08:00:00Z");

  @Test
  void theRecordIsKeptByTheStatusAndTheDecision() {
    assertThat(Retention.endOf("REJECTED", true, AT)).contains(AT.plus(Duration.ofDays(1827)));
    assertThat(Retention.endOf("FAILED", false, AT)).contains(AT.plus(Duration.ofDays(1827)));
    assertThat(Retention.endOf("CANCELLED", false, AT)).contains(AT.plus(Duration.ofDays(30)));
    assertThat(Retention.endOf("EXPIRED", true, AT)).contains(AT.plus(Duration.ofDays(1827)));
    assertThat(Retention.endOf("COMPLETED", true, AT)).isEmpty();
    assertThat(Retention.endOf("DRAFT", false, AT)).isEmpty();
  }

  @Test
  void theAccountEndsAtTheStartOfTheDayOfTheBank() {
    assertThat(Retention.endAfterClosing(LocalDate.parse("2019-01-01")))
        .isEqualTo(Instant.parse("2024-01-01T17:00:00Z"));
  }
}
