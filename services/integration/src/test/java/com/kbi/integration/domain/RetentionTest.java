package com.kbi.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RetentionTest {
  private static final Instant AT = Instant.parse("2025-01-01T00:00:00Z");

  @ParameterizedTest
  @CsvSource({
    "REJECTED, true, 2030-01-02T00:00:00Z",
    "FAILED, false, 2030-01-02T00:00:00Z",
    "EXPIRED, true, 2030-01-02T00:00:00Z",
    "CANCELLED, true, 2030-01-02T00:00:00Z",
    "EXPIRED, false, 2025-01-31T00:00:00Z",
    "CANCELLED, false, 2025-01-31T00:00:00Z",
  })
  void anApplicationThatEndedWithoutAnAccountIsKeptForItsPeriod(
      String status, boolean decided, Instant end) {
    assertThat(Retention.endOf(status, decided, AT)).contains(end);
  }

  @Test
  void anOpenApplicationHasNoEndYet() {
    assertThat(Retention.endOf("COMPLETED", true, AT)).isEmpty();
    assertThat(Retention.endOf("SUBMITTED", false, AT)).isEmpty();
  }

  @Test
  void theClosingDayStartsInTheTimeOfTheBank() {
    assertThat(Retention.endAfterClosing(LocalDate.parse("2025-06-01")))
        .isEqualTo(Instant.parse("2030-06-01T17:00:00Z"));
  }
}
