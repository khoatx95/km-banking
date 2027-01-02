package com.kbi.ekyc.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What the captures of a recovery have to show (PRD-005 FR-011 to FR-013 and FR-029). */
class RecoveryRulesTest {
  private static final LocalDate SUBMITTED = LocalDate.of(2027, 1, 2);
  private static final String ACCOUNT = "001090000001";
  private static final EkycPolicy POLICY =
      new EkycPolicy(
          "1",
          "approver",
          Instant.EPOCH,
          new EkycPolicy.Thresholds(0.8, 0.65, 0.3, 0.7, 0.8),
          new EkycPolicy.RecoveryThresholds(
              new EkycPolicy.Likeness(0.8, 0.65), new EkycPolicy.Likeness(0.75, 0.6)),
          "hash");

  private static RecoveryAssessment.Result assess(
      String number,
      LocalDate expires,
      @Nullable Double attack,
      @Nullable Double chipLikeness,
      @Nullable Double earlierLikeness) {
    var chip =
        new ChipData(
            "C00000002",
            number,
            "Nguyễn Văn A",
            LocalDate.of(1990, 1, 1),
            "M",
            "VNM",
            "Ha Noi",
            expires,
            "signed");
    var measured = new RecoveryAssessment.Measured(attack, chipLikeness, earlierLikeness);
    return RecoveryAssessment.of(chip, ACCOUNT, measured, SUBMITTED, POLICY);
  }

  private static RecoveryAssessment.Result faces(
      @Nullable Double chipLikeness, @Nullable Double earlierLikeness) {
    return assess(ACCOUNT, SUBMITTED, 0.1, chipLikeness, earlierLikeness);
  }

  /** AC-010: a reissued card has another document number and passes. */
  @Test
  void reissuedCardOfTheSameCitizenPassesOnItsLastDay() {
    assertThat(faces(0.9, 0.9).verdict()).isEqualTo(Verdict.PASS);
  }

  /** AC-010: the card of another person fails, whatever the faces show. */
  @Test
  void otherIdentityNumberAndExpiredCardDoNotPass() {
    assertThat(assess("001090000002", SUBMITTED.minusDays(1), 0.1, 0.9, 0.9).reasons())
        .containsExactly("document-expired", "identity-number-differs");
  }

  /** AC-010: a face that matches the portrait but not the earlier selfie fails. */
  @Test
  void bothFaceMatchesHaveTheirOwnLimits() {
    assertThat(faces(0.9, 0.59).reasons()).containsExactly("face-mismatch-onboarding");
    assertThat(faces(0.64, 0.9).reasons()).containsExactly("face-mismatch-chip");
    assertThat(faces(null, null).reasons())
        .containsExactly("face-mismatch-chip", "face-mismatch-onboarding");
    assertThat(faces(0.8, 0.75).verdict()).isEqualTo(Verdict.PASS);
    assertThat(faces(0.79, 0.74).verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(faces(0.65, 0.6).reasons())
        .containsExactly("face-match-uncertain-chip", "face-match-uncertain-onboarding");
  }

  /** AC-011: a replayed video fails. */
  @Test
  void livenessUsesTheAttackLimits() {
    assertThat(assess(ACCOUNT, SUBMITTED, 0.7, 0.9, 0.9).reasons())
        .containsExactly("presentation-attack");
    assertThat(assess(ACCOUNT, SUBMITTED, null, 0.9, 0.9).reasons())
        .containsExactly("presentation-attack");
    assertThat(assess(ACCOUNT, SUBMITTED, 0.3, 0.9, 0.9).reasons())
        .containsExactly("liveness-uncertain");
  }

  @Test
  void faceLimitsOutOfRangeOrOrderAreRefused() {
    assertThatThrownBy(() -> new EkycPolicy.Likeness(0.6, 0.65))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new EkycPolicy.Likeness(1.1, 0.6))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new EkycPolicy.Likeness(0.8, -0.1))
        .isInstanceOf(IllegalStateException.class);
  }

  /** FR-029: an expired or cancelled recovery keeps its records 30 days. */
  @Test
  void recordsOfRecoveryThatDidNotCompleteEndAfterThirtyDays() {
    Instant at = Instant.parse("2027-01-02T00:00:00Z");
    assertThat(Retention.endOfRecovery("EXPIRED", at)).contains(at.plus(Retention.AFTER_DRAFT));
    assertThat(Retention.endOfRecovery("CANCELLED", at)).contains(at.plus(Retention.AFTER_DRAFT));
    assertThat(Retention.endOfRecovery("COMPLETED", at)).isEmpty();
    assertThat(Retention.endOfRecovery("REJECTED", at)).isEmpty();
  }
}
