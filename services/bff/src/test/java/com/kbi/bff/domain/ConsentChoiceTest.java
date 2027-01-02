package com.kbi.bff.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A consent counts only for the text that the customer was shown (PRD-004 FR-008). */
class ConsentChoiceTest {
  private static final ConsentText SHOWN =
      new ConsentText(
          ConsentPurpose.BIOMETRIC, "v2", "approver", Instant.parse("2026-12-30T00:00:00Z"), "yes");

  @Test
  void theSamePurposeAndVersionNameTheText() {
    assertThat(new ConsentChoice(ConsentPurpose.BIOMETRIC, "v2").names(SHOWN)).isTrue();
  }

  @ParameterizedTest
  @CsvSource({"BIOMETRIC, v1", "DATA_PROCESSING, v2", "DATA_PROCESSING, v1"})
  void anotherPurposeOrVersionDoesNot(ConsentPurpose purpose, String version) {
    assertThat(new ConsentChoice(purpose, version).names(SHOWN)).isFalse();
  }
}
