package com.kbi.ekyc.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One stored check (PRD-001 FR-025): the outcome and what is behind it. It holds scores and codes,
 * never the data or the images of a person.
 *
 * @param checkId the check
 * @param applicationId the application
 * @param commandId the command it answered
 * @param outcome the result
 * @param reasonCodes why, in codes
 * @param checkedAt when it was checked
 * @param policyVersion the approved thresholds that were applied
 * @param evidence what is behind the result; absent when there was nothing to check
 * @param recoveryId the recovery whose captures were checked; absent for a check of onboarding
 */
public record EkycCheck(
    UUID checkId,
    UUID applicationId,
    UUID commandId,
    Outcome outcome,
    List<String> reasonCodes,
    Instant checkedAt,
    String policyVersion,
    @Nullable Evidence evidence,
    @Nullable UUID recoveryId) {
  /**
   * The scores, thresholds and versions behind a result.
   *
   * @param findings the scores and versions
   * @param thresholds the limits that were applied
   * @param adult whether the applicant was 18 or over on the day of submission
   * @param citizen whether the applicant is a Vietnamese citizen
   * @param onboardingMatch the match with the selfie of the onboarding, of a recovery only
   */
  public record Evidence(
      Scores findings,
      EkycPolicy.Thresholds thresholds,
      boolean adult,
      boolean citizen,
      @Nullable OnboardingMatch onboardingMatch) {}

  /** How alike the new selfie and that of the onboarding are, and the limits applied. */
  public record OnboardingMatch(@Nullable Double score, EkycPolicy.Likeness limits) {}

  /** The scores of a capture, as far as they were measured. */
  public record Scores(
      boolean chipAuthentic,
      @Nullable Double faceScore,
      @Nullable Double attackScore,
      @Nullable Double textConfidence,
      List<String> modelVersions) {
    /** Keeps an unchangeable copy of the versions. */
    public Scores {
      modelVersions = List.copyOf(modelVersions);
    }
  }

  /** Keeps an unchangeable copy of the reason codes. */
  public EkycCheck {
    reasonCodes = List.copyOf(reasonCodes);
  }

  /** The reason of a check for which a file had not been captured at all. */
  public static final String CAPTURE_MISSING = "capture-missing";

  /**
   * The outcome, given how many earlier captures of the application did not pass: the third capture
   * without a pass fails, and nothing passes after it (PRD-001 FR-025). A check that found nothing
   * captured does not count.
   */
  public static Outcome outcome(Verdict verdict, List<String> reasons, int failedBefore) {
    if (failedBefore >= EkycPolicy.CAPTURES) {
      return Outcome.FAILED;
    }
    if (verdict == Verdict.PASS) {
      return Outcome.PASSED;
    }
    if (counts(reasons) && failedBefore + 1 >= EkycPolicy.CAPTURES) {
      return Outcome.FAILED;
    }
    return verdict == Verdict.INCONCLUSIVE ? Outcome.INCONCLUSIVE : Outcome.RECAPTURE;
  }

  /** Whether this check counts as a capture without a pass. */
  public boolean countsAgainstTheLimit() {
    return outcome != Outcome.PASSED && counts(reasonCodes);
  }

  private static boolean counts(List<String> reasons) {
    return !reasons.contains(CAPTURE_MISSING);
  }
}
