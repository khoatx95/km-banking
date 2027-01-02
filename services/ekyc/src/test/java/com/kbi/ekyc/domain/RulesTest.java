package com.kbi.ekyc.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class RulesTest {
  private static final LocalDate SUBMITTED = LocalDate.of(2026, 12, 29);
  private static final EkycPolicy.Thresholds LIMITS =
      new EkycPolicy.Thresholds(0.8, 0.65, 0.3, 0.7, 0.8);
  private static final EkycPolicy.RecoveryThresholds RECOVERY =
      new EkycPolicy.RecoveryThresholds(
          new EkycPolicy.Likeness(0.8, 0.65), new EkycPolicy.Likeness(0.75, 0.6));

  private static ChipData chip(LocalDate born, LocalDate expires) {
    return new ChipData(
        "001090000001", "001090000001", "Nguyễn Văn A", born, "M", "VNM", "Ha Noi", expires, "s");
  }

  private static Findings findings(double likeness, double attack) {
    return new Findings(
        new Registered("NGUYỄN  VĂN A", LocalDate.of(1990, 1, 1)),
        true,
        new CardText("001090000001", "nguyễn văn a", 0.9),
        likeness,
        attack,
        List.of());
  }

  private static Assessment assess(double likeness, double attack) {
    ChipData chip = chip(LocalDate.of(1990, 1, 1), SUBMITTED);
    return Assessment.of(chip, findings(likeness, attack), SUBMITTED, LIMITS);
  }

  @Test
  void namesMatchWhateverTheirCaseAndSpacingAndTheCardIsValidOnItsLastDay() {
    assertThat(assess(0.9, 0.1).verdict()).isEqualTo(Verdict.PASS);
  }

  @Test
  void eachThresholdIsInclusiveOnTheSafeSide() {
    assertThat(assess(0.8, 0.29).verdict()).isEqualTo(Verdict.PASS);
    assertThat(assess(0.79, 0.1).reasons()).containsExactly("face-match-uncertain");
    assertThat(assess(0.65, 0.1).verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(assess(0.64, 0.1).reasons()).containsExactly("face-mismatch");
    assertThat(assess(0.9, 0.3).reasons()).containsExactly("liveness-uncertain");
    assertThat(assess(0.9, 0.7).reasons()).containsExactly("presentation-attack");
  }

  @Test
  void anApplicantIsAdultFromTheEighteenthBirthday() {
    var onTheDay = chip(SUBMITTED.minusYears(18), SUBMITTED);
    var theDayBefore = chip(SUBMITTED.minusYears(18).plusDays(1), SUBMITTED);
    Findings found = findings(0.9, 0.1);

    assertThat(Assessment.of(onTheDay, found, SUBMITTED, LIMITS).adult()).isTrue();
    assertThat(Assessment.of(theDayBefore, found, SUBMITTED, LIMITS).adult()).isFalse();
  }

  @Test
  void theThirdCaptureWithoutPassFailsAndNothingPassesAfterIt() {
    var missing = List.of(EkycCheck.CAPTURE_MISSING);
    var mismatch = List.of("face-mismatch");

    assertThat(EkycCheck.outcome(Verdict.NOT_PASS, mismatch, 1)).isEqualTo(Outcome.RECAPTURE);
    assertThat(EkycCheck.outcome(Verdict.INCONCLUSIVE, mismatch, 0))
        .isEqualTo(Outcome.INCONCLUSIVE);
    assertThat(EkycCheck.outcome(Verdict.NOT_PASS, mismatch, 2)).isEqualTo(Outcome.FAILED);
    assertThat(EkycCheck.outcome(Verdict.INCONCLUSIVE, mismatch, 2)).isEqualTo(Outcome.FAILED);
    assertThat(EkycCheck.outcome(Verdict.PASS, List.of(), 2)).isEqualTo(Outcome.PASSED);
    assertThat(EkycCheck.outcome(Verdict.PASS, List.of(), 3)).isEqualTo(Outcome.FAILED);
    assertThat(EkycCheck.outcome(Verdict.NOT_PASS, missing, 2)).isEqualTo(Outcome.RECAPTURE);
  }

  @Test
  void policyNeedsVersionApproverAndThresholdsInOrder() {
    Instant at = Instant.EPOCH;

    assertThatThrownBy(() -> new EkycPolicy("", "a", at, LIMITS, RECOVERY, "h"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new EkycPolicy("1", " ", at, LIMITS, RECOVERY, "h"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(0.6, 0.65, 0.3, 0.7, 0.8))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(0.8, 0.65, 0.8, 0.7, 0.8))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(0.8, 0.65, 0.3, 0.7, 1.1))
        .isInstanceOf(IllegalStateException.class);
  }

  private static List<String> reasons(Findings found) {
    ChipData chip = chip(LocalDate.of(1990, 1, 1), SUBMITTED);
    return Assessment.of(chip, found, SUBMITTED, LIMITS).reasons();
  }

  private static Findings answers(
      @Nullable Registered registered, boolean asked, @Nullable CardText card) {
    return new Findings(registered, asked, card, 0.9, 0.1, List.of());
  }

  @Test
  void eachThingThatIsWrongWithTheCardIsNamed() {
    var born = LocalDate.of(1990, 1, 1);
    var known = new Registered("Nguyễn Văn A", born);
    var printed = new CardText("001090000001", "Nguyễn Văn A", 0.8);

    assertThat(reasons(answers(known, true, printed))).isEmpty();
    assertThat(reasons(answers(null, false, printed))).containsExactly("national-id-not-consented");
    assertThat(reasons(answers(null, true, printed))).containsExactly("identity-not-found");
    var otherBirthday = new Registered("Nguyễn Văn A", born.plusDays(1));
    assertThat(reasons(answers(otherBirthday, true, printed)))
        .containsExactly("national-id-mismatch");
    var otherName = new Registered("Nguyen Van A", born);
    assertThat(reasons(answers(otherName, true, printed))).containsExactly("national-id-mismatch");
    assertThat(reasons(answers(known, true, null))).containsExactly("card-not-readable");
    var unsure = new CardText("001090000001", "Nguyễn Văn A", 0.79);
    assertThat(reasons(answers(known, true, unsure))).containsExactly("card-text-uncertain");
    var otherNumber = new CardText("001090000002", "Nguyễn Văn A", 0.9);
    assertThat(reasons(answers(known, true, otherNumber))).containsExactly("card-text-mismatch");
  }

  @Test
  void thresholdsAreScoresFromZeroToOne() {
    assertThat(new EkycPolicy.Thresholds(1, 0, 0, 1, 0).facePass()).isEqualTo(1);
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(0.8, -0.1, 0.3, 0.7, 0.8))
        .hasMessageContaining("face");
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(1.1, 0.6, 0.3, 0.7, 0.8))
        .hasMessageContaining("face");
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(0.8, 0.6, -0.1, 0.7, 0.8))
        .hasMessageContaining("attack");
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(0.8, 0.6, 0.3, 1.1, 0.8))
        .hasMessageContaining("attack");
    assertThatThrownBy(() -> new EkycPolicy.Thresholds(0.8, 0.6, 0.3, 0.7, -0.1))
        .hasMessageContaining("text");
    Instant at = Instant.EPOCH;
    assertThat(new EkycPolicy("v".repeat(40), "a", at, LIMITS, RECOVERY, "h").version())
        .hasSize(40);
    assertThatThrownBy(() -> new EkycPolicy("v".repeat(41), "a", at, LIMITS, RECOVERY, "h"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void onlyCaptureWithoutPassCountsAndMissingFileIsNoCapture() {
    assertThat(check(Outcome.PASSED, List.of()).countsAgainstTheLimit()).isFalse();
    assertThat(check(Outcome.INCONCLUSIVE, List.of("liveness-uncertain")).countsAgainstTheLimit())
        .isTrue();
    assertThat(check(Outcome.RECAPTURE, List.of(EkycCheck.CAPTURE_MISSING)).countsAgainstTheLimit())
        .isFalse();
  }

  @Test
  void personalDataIsNotWrittenByToString() {
    String written =
        chip(LocalDate.of(1990, 1, 1), SUBMITTED).toString()
            + new Registered("Nguyễn Văn A", SUBMITTED)
            + new CardText("001090000001", "Nguyễn Văn A", 0.9);

    assertThat(written).doesNotContain("001090000001", "Nguyễn", "1990");
  }

  private static EkycCheck check(Outcome outcome, List<String> reasons) {
    var id = UUID.randomUUID();
    return new EkycCheck(id, id, id, outcome, reasons, Instant.EPOCH, "1", null, null);
  }

  @Test
  void chipIsUsedOnlyWhenEveryUploadedGroupHasItsSignedHash() {
    byte[] portrait = {1};
    byte[] personal = {2};
    var file = new ChipFile(null, Map.of(2, portrait, 13, personal));
    var signed =
        new SignedHashes("SHA-256", Map.of(2, sha256(portrait), 13, sha256(personal), 14, "00"));

    assertThat(ChipIntegrity.problem(file, signed, sha256(portrait))).isEmpty();
    assertThat(ChipIntegrity.problem(file, signed, sha256(personal)))
        .contains("portrait-not-from-chip");
    var unsigned = new SignedHashes("SHA-256", Map.of(2, sha256(portrait)));
    assertThat(ChipIntegrity.problem(file, unsigned, sha256(portrait)))
        .contains("chip-data-changed");
    var extra = new ChipFile(null, Map.of(2, portrait, 13, personal, 11, personal));
    assertThat(ChipIntegrity.problem(extra, signed, sha256(portrait)))
        .contains("chip-data-changed");
  }

  @Test
  void weakHashAlgorithmsAreNotAccepted() {
    var file = new ChipFile(null, Map.of());
    var weak = new SignedHashes("SHA-1", Map.of());

    assertThat(ChipIntegrity.problem(file, weak, "")).contains("chip-not-authentic");
    assertThat(file).hasToString("ChipFile[redacted]");
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  @Test
  void twoLimitsMayBeTheSame() {
    var narrow = new EkycPolicy.Thresholds(0.7, 0.7, 0.4, 0.4, 0.8);

    assertThat(narrow.facePass()).isEqualTo(narrow.faceReview());
    assertThat(narrow.attackReject()).isEqualTo(narrow.attackReview());
  }

  @Test
  void theFormOfPersonalDataSaysThatItIsHidden() {
    assertThat(chip(SUBMITTED, SUBMITTED)).hasToString("ChipData[redacted]");
    assertThat(new Registered("Nguyễn Văn A", SUBMITTED)).hasToString("Registered[redacted]");
    assertThat(new CardText("001090000001", "Nguyễn Văn A", 0.9))
        .hasToString("CardText[confidence=0.9]");
  }
}
