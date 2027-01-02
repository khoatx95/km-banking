package com.kbi.risk.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The rules of PRD-001 FR-029, FR-031 and FR-040 and the retention of FR-037. */
class RulesTest {
  private static final Rules RULES = new Rules(0.9, 0.15, 0.9, 20, 20, 20, 40, 100);
  private static final ScreeningFacts CLEAR =
      new ScreeningFacts(UUID.randomUUID(), false, List.of());

  private static EkycFacts ekyc(
      boolean passed,
      boolean adult,
      boolean citizen,
      @Nullable Double face,
      @Nullable Double attack,
      @Nullable Double text) {
    return new EkycFacts(
        UUID.randomUUID(), passed, new EkycFacts.Scores(adult, citizen, face, attack, text));
  }

  private static EkycFacts clean() {
    return ekyc(true, true, true, 0.97, 0.02, 0.98);
  }

  private static Verdict decide(
      @Nullable EkycFacts ekyc, @Nullable ScreeningFacts screening, SimOwner owner) {
    return RULES.decide(new Facts(ekyc, screening, owner));
  }

  @Test
  void onlyCompleteAndCleanFactsAreApproved() {
    Verdict verdict = decide(clean(), CLEAR, SimOwner.MATCH);

    assertThat(verdict.outcome()).isEqualTo(Outcome.APPROVE);
    assertThat(verdict.score()).isZero();
    assertThat(verdict.reasonCodes()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "0.9, 0.14, 0.9, 0",
    "0.89, 0.14, 0.9, 20",
    "0.9, 0.15, 0.9, 20",
    "0.9, 0.14, 0.89, 20",
    "0.89, 0.15, 0.89, 60",
    ", , , 60",
  })
  void eachWeakSignalAddsItsPointsFromItsBoundary(
      @Nullable Double face, @Nullable Double attack, @Nullable Double text, int score) {
    Verdict verdict = decide(ekyc(true, true, true, face, attack, text), CLEAR, SimOwner.MATCH);

    assertThat(verdict.score()).isEqualTo(score);
    assertThat(verdict.outcome()).isEqualTo(score >= 40 ? Outcome.REVIEW : Outcome.APPROVE);
  }

  @Test
  void whatIsMissingOrDoubtfulGoesToReview() {
    assertThat(decide(null, null, SimOwner.UNAVAILABLE).reasonCodes())
        .containsExactly("input-ekyc-missing", "input-screening-missing", "sim-owner-unavailable");
    assertThat(decide(clean(), CLEAR, SimOwner.MISMATCH).reasonCodes())
        .containsExactly("sim-owner-mismatch");
    var unscored = new EkycFacts(UUID.randomUUID(), false, null);
    Verdict verdict = decide(unscored, CLEAR, SimOwner.MATCH);
    assertThat(verdict.outcome()).isEqualTo(Outcome.REVIEW);
    assertThat(verdict.reasonCodes()).containsExactly("ekyc-inconclusive", "input-ekyc-missing");
  }

  @Test
  void rejectionNamesOnlyTheHardRulesAndNoScoreOverridesThem() {
    var hit = new ScreeningFacts(UUID.randomUUID(), true, List.of("screening-watchlist"));

    Verdict verdict = decide(ekyc(true, false, false, 0.99, 0.0, 0.99), hit, SimOwner.MISMATCH);

    assertThat(verdict.outcome()).isEqualTo(Outcome.REJECT);
    assertThat(verdict.reasonCodes()).containsExactly("under-age", "not-citizen");
  }

  @Test
  void scoreRejectsFromItsLimitWhenTheRulesSetOne() {
    var strict = new Rules(0.9, 0.15, 0.9, 20, 20, 20, 20, 60);
    var weak = new Facts(ekyc(true, true, true, 0.5, 0.5, 0.5), CLEAR, SimOwner.MATCH);

    Verdict verdict = strict.decide(weak);

    assertThat(verdict.outcome()).isEqualTo(Outcome.REJECT);
    assertThat(verdict.reasonCodes()).containsExactly("score-high");
  }

  @Test
  void noMoreThanSixteenReasonsAreNamed() {
    List<String> many = IntStream.range(0, 30).mapToObj(number -> "code-" + number).toList();
    var hit = new ScreeningFacts(UUID.randomUUID(), true, many);

    assertThat(decide(clean(), hit, SimOwner.MATCH).reasonCodes()).hasSize(16);
  }

  @Test
  void theStatusAndTheDecisionSetTheEndOfTheRecordPeriod() {
    Instant at = Instant.parse("2026-01-01T00:00:00Z");

    assertThat(Retention.endOf("CANCELLED", false, at)).contains(at.plus(Retention.AFTER_DRAFT));
    assertThat(Retention.endOf("EXPIRED", true, at)).contains(at.plus(Retention.AFTER_DECISION));
    assertThat(Retention.endOf("REJECTED", false, at)).contains(at.plus(Retention.AFTER_DECISION));
    assertThat(Retention.endOf("PROCESSING", true, at)).isEmpty();
  }

  @Test
  void scoreReachesEachLimitFromTheLimitOn() {
    var rules = new Rules(0.9, 0.15, 0.9, 20, 20, 20, 40, 60);

    assertThat(rules.decide(weak(0.5, 0.5, 0.95)).outcome()).isEqualTo(Outcome.REVIEW);
    assertThat(rules.decide(weak(0.5, 0.5, 0.95)).reasonCodes()).containsExactly("score-high");
    assertThat(rules.decide(weak(0.5, 0.5, 0.5)).outcome()).isEqualTo(Outcome.REJECT);
    assertThat(rules.decide(weak(0.5, 0.1, 0.95)).outcome()).isEqualTo(Outcome.APPROVE);
  }

  private static Facts weak(double face, double attack, double text) {
    return new Facts(ekyc(true, true, true, face, attack, text), CLEAR, SimOwner.MATCH);
  }

  @Test
  void rulesMayUseTheEndsOfEveryRange() {
    assertThat(new Rules(0, 0, 0, 0, 0, 0, 1, 1).rejectScore()).isEqualTo(1);
    assertThat(new Rules(1, 1, 1, 0, 0, 0, 1, 2).faceComfort()).isEqualTo(1);
  }

  @ParameterizedTest
  @CsvSource({
    "-0.1, 0.5, 0.5, 1, 1, 1, 1, 2",
    "1.1, 0.5, 0.5, 1, 1, 1, 1, 2",
    "0.5, 1.1, 0.5, 1, 1, 1, 1, 2",
    "0.5, 0.5, 1.1, 1, 1, 1, 1, 2",
    "0.5, 0.5, 0.5, -1, 1, 1, 1, 2",
    "0.5, 0.5, 0.5, 1, -1, 1, 1, 2",
    "0.5, 0.5, 0.5, 1, 1, -1, 1, 2",
    "0.5, 0.5, 0.5, 1, 1, 1, 0, 2",
    "0.5, 0.5, 0.5, 1, 1, 1, 2, 1",
  })
  void rulesOutOfRangeAreRefused(
      double face,
      double attack,
      double text,
      int facePoints,
      int attackPoints,
      int textPoints,
      int review,
      int reject) {
    assertThatThrownBy(() ->
            new Rules(face, attack, text, facePoints, attackPoints, textPoints, review, reject))
        .isInstanceOf(IllegalStateException.class);
  }

  // PRD-001 FR-041
  @Test
  void policyNeedsVersionAndRecordedApproval() {
    Instant at = Instant.EPOCH;

    assertThat(new RiskPolicy("v".repeat(40), "a", at, RULES, "h").version()).hasSize(40);
    for (String version : List.of(" ", "v".repeat(41))) {
      assertThatThrownBy(() -> new RiskPolicy(version, "a", at, RULES, "h"))
          .isInstanceOf(IllegalStateException.class);
    }
    assertThatThrownBy(() -> new RiskPolicy("1", " ", at, RULES, "h"))
        .isInstanceOf(IllegalStateException.class);
  }
}
