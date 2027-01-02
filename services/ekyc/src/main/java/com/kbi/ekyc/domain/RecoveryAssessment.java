package com.kbi.ekyc.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the captures of a recovery with a genuine and unchanged chip show (PRD-005 FR-011 to
 * FR-013): the card is valid and names the account, the selfie is of a living person, and it
 * matches both the portrait of the chip and the selfie of the onboarding.
 */
public final class RecoveryAssessment {
  private RecoveryAssessment() {}

  /**
   * The measured scores; one that the vendor declined, or that had nothing to compare, is absent.
   *
   * @param attack how likely the new selfie is a presentation attack
   * @param chipLikeness how alike it and the portrait of the chip are
   * @param onboardingLikeness how alike it and the selfie of the onboarding are
   */
  public record Measured(
      @Nullable Double attack,
      @Nullable Double chipLikeness,
      @Nullable Double onboardingLikeness) {}

  /** The outcome of one capture and why. */
  public record Result(Verdict verdict, List<String> reasons) {
    /** Keeps an unchangeable copy of the reasons. */
    public Result {
      reasons = List.copyOf(reasons);
    }
  }

  /**
   * Judges a capture on the day of submission.
   *
   * @param accountNumber the identity number of the account
   */
  public static Result of(
      ChipData chip,
      String accountNumber,
      Measured measured,
      LocalDate submitted,
      EkycPolicy policy) {
    List<String> failed = new ArrayList<>();
    List<String> uncertain = new ArrayList<>();
    if (chip.dateOfExpiry().isBefore(submitted)) {
      failed.add("document-expired");
    }
    // A reissued card has another document number and the same identity number.
    if (!chip.identityNumber().equals(accountNumber)) {
      failed.add("identity-number-differs");
    }
    liveness(measured.attack(), policy.thresholds(), failed, uncertain);
    face(measured.chipLikeness(), policy.recovery().chip(), "chip", failed, uncertain);
    face(
        measured.onboardingLikeness(),
        policy.recovery().onboarding(),
        "onboarding",
        failed,
        uncertain);
    if (!failed.isEmpty()) {
      return new Result(Verdict.NOT_PASS, failed);
    }
    return new Result(uncertain.isEmpty() ? Verdict.PASS : Verdict.INCONCLUSIVE, uncertain);
  }

  private static void liveness(
      @Nullable Double attack,
      EkycPolicy.Thresholds limits,
      List<String> failed,
      List<String> uncertain) {
    if (attack == null || attack >= limits.attackReject()) {
      failed.add("presentation-attack");
    } else if (attack >= limits.attackReview()) {
      uncertain.add("liveness-uncertain");
    }
  }

  private static void face(
      @Nullable Double likeness,
      EkycPolicy.Likeness limits,
      String with,
      List<String> failed,
      List<String> uncertain) {
    if (likeness == null || likeness < limits.review()) {
      failed.add("face-mismatch-" + with);
    } else if (likeness < limits.pass()) {
      uncertain.add("face-match-uncertain-" + with);
    }
  }
}
