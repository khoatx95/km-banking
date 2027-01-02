package com.kbi.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecoveryRulesTest {
  private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

  private static Recovery checking(Set<WarningSign> signs) {
    var account = new Recovery.Account(UUID.randomUUID(), UUID.randomUUID());
    return Recovery.started(UUID.randomUUID(), account, signs, NOW)
        .moved(RecoveryStatus.CHECKING, NOW);
  }

  private static CheckResults results(OwnerOutcome owner, EkycOutcome ekyc) {
    return new CheckResults(owner, ekyc, UUID.randomUUID());
  }

  @Test
  void endedRecoveryHasNoTransition() {
    Arrays.stream(RecoveryStatus.values())
        .filter(RecoveryStatus::terminal)
        .forEach(status ->
            assertThat(RecoveryEvent.values())
                .allSatisfy(event -> assertThat(RecoveryTable.next(status, event)).isEmpty()));
  }

  @Test
  void onlyTheEventsThatReplaceReachCompleted() {
    for (RecoveryStatus status : RecoveryStatus.values()) {
      for (RecoveryEvent event : RecoveryEvent.values()) {
        RecoveryTable.next(status, event)
            .ifPresent(
                next -> assertThat(next == RecoveryStatus.COMPLETED).isEqualTo(event.replaces()));
      }
    }
  }

  /** PRD-005 FR-015, FR-016. */
  @Test
  void passedChecksWaitUnlessAnEarlierCredentialConfirmed() {
    var passed = results(OwnerOutcome.MATCH, EkycOutcome.PASSED);
    var recovery = checking(Set.of());

    assertThat(RecoveryRules.decide(recovery, passed, false)).contains(RecoveryEvent.CHECKS_PASSED);
    assertThat(RecoveryRules.decide(recovery, passed, true))
        .contains(RecoveryEvent.CHECKS_PASSED_WITH_EARLIER_CREDENTIAL);
    assertThat(RecoveryRules.decide(recovery, CheckResults.none(), true)).isEmpty();
  }

  /** A confirmation never replaces a check (PRD-005 FR-016). */
  @Test
  void confirmationDoesNotReplaceCheckOrReview() {
    var signed = checking(Set.of(WarningSign.REPEATED));

    assertThat(RecoveryRules.decide(signed, results(OwnerOutcome.MATCH, EkycOutcome.PASSED), true))
        .contains(RecoveryEvent.REVIEW_REQUIRED);
    assertThat(
            RecoveryRules.decide(
                checking(Set.of()), results(OwnerOutcome.MATCH, EkycOutcome.FAILED), true))
        .contains(RecoveryEvent.CHECKS_FAILED);
    assertThat(
            RecoveryRules.reviewReasons(
                signed, results(OwnerOutcome.UNAVAILABLE, EkycOutcome.INCONCLUSIVE)))
        .containsExactly("repeated", "check-inconclusive", "sim-owner-unavailable");
  }

  @Test
  void commandIsSentAgainLaterEachTimeUpToOneHour() {
    assertThat(RecoveryWork.resendAfter(1)).isEqualTo(Duration.ofMinutes(1));
    assertThat(RecoveryWork.resendAfter(2)).isEqualTo(Duration.ofMinutes(2));
    assertThat(RecoveryWork.resendAfter(7)).isEqualTo(Duration.ofHours(1));
    assertThat(RecoveryWork.resendAfter(1000)).isEqualTo(Duration.ofHours(1));
  }
}
