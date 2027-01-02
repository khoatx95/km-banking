package com.kbi.console.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReasonTest {
  @Test
  void theCodesAreThoseOfReview() {
    assertThat(Arrays.stream(Reason.values()).map(Reason::code))
        .containsExactly(
            "identity-confirmed",
            "false-positive-match",
            "number-owner-explained",
            "sanctions-match-confirmed",
            "identity-not-confirmed",
            "suspected-fraud",
            "image-unreadable",
            "information-inconsistent");
  }

  @Test
  void eachReasonBelongsToOneOutcomeAndHasWords() {
    assertThat(Reason.of("suspected-fraud")).contains(Reason.SUSPECTED_FRAUD);
    assertThat(Reason.SUSPECTED_FRAUD.outcome()).isEqualTo(Outcome.REJECT);
    assertThat(Reason.IDENTITY_CONFIRMED.outcome()).isEqualTo(Outcome.APPROVE);
    assertThat(Reason.IMAGE_UNREADABLE.outcome()).isEqualTo(Outcome.MORE_INFORMATION);
    assertThat(Reason.of("because")).isEmpty();
    assertThat(Arrays.stream(Reason.values()).map(Reason::label)).doesNotContain("");
  }

  @Test
  void onlyTheRolesOfTheConsoleCount() {
    assertThat(Role.of(List.of("reviewer", "offline_access", "compliance")))
        .containsExactlyInAnyOrder(Role.REVIEWER, Role.COMPLIANCE);
    assertThat(Role.of(List.of())).isEmpty();
  }

  @Test
  void everyStateOfLegalHoldHasItsOwnWords() {
    assertThat(Arrays.stream(HoldStatus.values()).map(HoldStatus::label))
        .doesNotContain("")
        .doesNotHaveDuplicates();
  }
}
