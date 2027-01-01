package com.kbi.risk.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What the eKYC check found, as risk read it (PRD-001 FR-030).
 *
 * @param checkId the check
 * @param passed whether every part of the capture passed
 * @param scores absent when the check could not judge a capture
 */
public record EkycFacts(UUID checkId, boolean passed, @Nullable Scores scores) {
  /**
   * The judged values of a capture.
   *
   * @param adult whether the applicant was 18 or over on the day of submission
   * @param citizen whether the applicant is a Vietnamese citizen
   * @param faceScore likeness of the selfie and the portrait of the chip; absent when not matched
   * @param attackScore how likely the selfie is an attack; absent when not judged
   * @param textConfidence how sure the printed text was read; absent when not read
   */
  public record Scores(
      boolean adult,
      boolean citizen,
      @Nullable Double faceScore,
      @Nullable Double attackScore,
      @Nullable Double textConfidence) {}
}
