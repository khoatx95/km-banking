package com.kbi.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RetentionTest {
  private static final Instant AT = Instant.parse("2026-03-01T10:00:00Z");

  @ParameterizedTest
  @CsvSource({
    "REJECTED, true, 1827",
    "FAILED, false, 1827",
    "EXPIRED, false, 30",
    "EXPIRED, true, 1827",
    "CANCELLED, false, 30",
    "CANCELLED, true, 1827"
  })
  void anEndedApplicationKeepsItsRecordsForItsPeriod(String status, boolean decided, int days) {
    assertThat(Retention.endOf(status, decided, AT)).hasValue(AT.plusSeconds(days * 86_400L));
  }

  @Test
  void anOpenOrApprovedApplicationHasNoEndYet() {
    assertThat(Retention.endOf("APPROVED", true, AT)).isEmpty();
    assertThat(Retention.endOf("IN_REVIEW", false, AT)).isEmpty();
  }
}
