package com.kbi.bff.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The consent texts of PRD-004 FR-008 and the refusals of FR-009. */
class ConsentTextTest {
  private static ConsentText text(String version, String approver, String words) {
    return new ConsentText(
        ConsentPurpose.BIOMETRIC, version, approver, Instant.parse("2026-12-30T00:00:00Z"), words);
  }

  @ParameterizedTest
  @CsvSource({"' ', approver, words", "v1, ' ', words", "v1, approver, ' '"})
  void textWithoutVersionApprovalOrWordsIsRefused(String version, String approver, String words) {
    assertThatThrownBy(() -> text(version, approver, words))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void theDigestIsThatOfTheWords() {
    assertThat(text("v1", "approver", "Đồng ý").digest())
        .isEqualTo(Terms.sha256("Đồng ý".getBytes(StandardCharsets.UTF_8)))
        .hasSize(64);
  }

  @Test
  void refusalOfOwnerKeepsItsListedReasonAndItsWait() {
    var refused = RefusedException.ofOwner(Refusal.UNPROCESSABLE, "CODE_WRONG", OptionalLong.of(0));

    assertThat(refused.reason()).isEqualTo("CODE_WRONG");
    assertThat(refused.retryAfterSeconds()).hasValue(0);
    assertThat(
            RefusedException.ofOwner(Refusal.CONFLICT, "SANCTIONS_HIT", OptionalLong.empty())
                .reason())
        .isEqualTo(Reasons.GENERAL);
  }

  @Test
  void refusalOfBffNamesItselfAndNoWait() {
    assertThat(new RefusedException(Refusal.NO_STEP_TOKEN).reason()).isEqualTo("NO_STEP_TOKEN");
    assertThat(new RefusedException(Refusal.UNAVAILABLE).retryAfterSeconds()).isEmpty();
  }
}
