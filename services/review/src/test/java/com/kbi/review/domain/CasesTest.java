package com.kbi.review.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The rules of a case and of the working time, without a database. */
class CasesTest {
  private static final Instant NOW = Instant.parse("2026-12-30T03:00:00Z");

  private static ReviewCase opened(String... reasons) {
    return ReviewCase.open(UUID.randomUUID(), UUID.randomUUID(), null, List.of(reasons), NOW);
  }

  // Vietnam is 7 hours ahead: 25 December 2026 is a Friday.
  @ParameterizedTest
  @CsvSource({
    "2026-12-23T09:00:00+07:00, 2026-12-23T13:00:00+07:00",
    "2026-12-23T13:00:00+07:00, 2026-12-23T17:00:00+07:00",
    "2026-12-23T16:00:00+07:00, 2026-12-24T11:00:00+07:00",
    "2026-12-23T06:00:00+07:00, 2026-12-23T12:00:00+07:00",
    "2026-12-23T17:00:00+07:00, 2026-12-24T12:00:00+07:00",
    "2026-12-25T16:00:00+07:00, 2026-12-28T11:00:00+07:00",
    "2026-12-26T10:00:00+07:00, 2026-12-28T12:00:00+07:00",
    "2026-12-27T23:00:00+07:00, 2026-12-28T12:00:00+07:00"
  })
  void fourWorkingHoursSkipNightsAndWeekends(String opened, String due) {
    Instant from = ZonedDateTime.parse(opened).toInstant();

    assertThat(WorkingTime.after(from, Duration.ofHours(4)))
        .isEqualTo(ZonedDateTime.parse(due).toInstant());
  }

  @Test
  void eightWorkingHoursIsTheTimeToDecideIn() {
    // Opened at 10:00 on a Wednesday: 8 working hours later is 09:00 on Thursday.
    ReviewCase waiting = opened();

    assertThat(waiting.decidedInTime(Instant.parse("2026-12-31T02:00:00Z"))).isTrue();
    assertThat(waiting.decidedInTime(Instant.parse("2026-12-31T02:00:01Z"))).isFalse();
  }

  @Test
  void onlyScreeningMakesCaseUrgent() {
    assertThat(opened("screening-match").priority()).isEqualTo(Priority.HIGH);
    assertThat(opened("face-uncertain").priority()).isEqualTo(Priority.NORMAL);
    assertThat(opened().status()).isEqualTo(CaseStatus.OPEN);
  }

  @Test
  void everyReasonIsFoundByItsCodeAndNamesOneOutcome() {
    for (Reason reason : Reason.values()) {
      assertThat(Reason.of(reason.code())).contains(reason);
    }
    assertThat(Reason.of("unknown")).isEmpty();
    assertThat(Reason.of("IDENTITY_CONFIRMED")).isEmpty();
  }

  @Test
  void decidedCaseAllowsNothingMore() {
    ReviewCase decided =
        opened()
            .claim("rita")
            .propose("rita", Reason.of("identity-confirmed").orElseThrow(), NOW)
            .claim("minh")
            .answer("minh", true);

    assertThat(decided.status()).isEqualTo(CaseStatus.DECIDED);
    assertThat(decided.assignee()).isNull();
    for (Runnable step :
        List.<Runnable>of(
            () -> decided.claim("hoa"),
            () -> decided.release("minh"),
            () -> decided.answer("hoa", true),
            () -> decided.requireHeldBy("minh"))) {
      assertThatThrownBy(step::run)
          .isInstanceOfSatisfying(
              RefusedException.class,
              refused -> assertThat(refused.refusal()).isEqualTo(Refusal.WRONG_STATE));
    }
  }

  private static void refused(Refusal refusal, Runnable step) {
    assertThatThrownBy(step::run)
        .isInstanceOfSatisfying(
            RefusedException.class, refused -> assertThat(refused.refusal()).isEqualTo(refusal));
  }

  private static ReviewCase proposed() {
    return opened()
        .claim("rita")
        .propose("rita", Reason.of("identity-confirmed").orElseThrow(), NOW);
  }

  // PRD-001 FR-032
  @Test
  void onlyTheReviewerWhoHoldsTheCaseActsOnIt() {
    ReviewCase held = opened().claim("rita");
    Reason reason = Reason.of("identity-confirmed").orElseThrow();

    refused(Refusal.ASSIGNED_TO_ANOTHER, () -> held.claim("minh"));
    refused(Refusal.NOT_ASSIGNED, () -> held.propose("minh", reason, NOW));
    refused(Refusal.NOT_ASSIGNED, () -> opened().propose("rita", reason, NOW));
    refused(Refusal.NOT_ASSIGNED, () -> held.release("minh"));
    refused(Refusal.NOT_ASSIGNED, () -> held.requireHeldBy("minh"));
    assertThat(held.claim("rita").assignee()).isEqualTo("rita");
    assertThat(held.release("rita").assignee()).isNull();
  }

  // PRD-001 FR-033
  @Test
  void theProposerNeverAnswersAndAnotherReviewerOnlyWhenHoldingTheCase() {
    refused(Refusal.SAME_PERSON, () -> proposed().claim("rita"));
    refused(Refusal.SAME_PERSON, () -> proposed().answer("rita", true));
    refused(Refusal.NOT_ASSIGNED, () -> proposed().answer("minh", true));
    refused(Refusal.NOT_ASSIGNED, () -> proposed().claim("minh").answer("hoa", true));
    refused(Refusal.WRONG_STATE, () -> opened().claim("minh").answer("minh", true));
  }

  @Test
  void decidedCaseIsClosedForItsProposerToo() {
    ReviewCase decided = proposed().claim("minh").answer("minh", true);

    refused(Refusal.WRONG_STATE, () -> decided.answer("rita", true));
    refused(Refusal.WRONG_STATE, () -> decided.claim("rita"));
  }

  @Test
  void disagreementOpensTheCaseAgain() {
    ReviewCase again = proposed().claim("minh").answer("minh", false);

    assertThat(again.status()).isEqualTo(CaseStatus.OPEN);
    assertThat(again.proposal()).isNull();
    assertThat(again.claim("rita").assignee()).isEqualTo("rita");
  }
}
