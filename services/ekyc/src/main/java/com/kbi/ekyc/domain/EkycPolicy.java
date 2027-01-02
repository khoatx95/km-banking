package com.kbi.ekyc.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;

/**
 * One approved version of the thresholds (PRD-001 FR-041, SAD-001 Versioned policies).
 *
 * @param version the version of the file
 * @param approver who approved it
 * @param approvedAt when
 * @param thresholds the limits of the scores
 * @param recovery the limits of the face matches of a recovery
 * @param contentHash SHA-256 of the file
 */
public record EkycPolicy(
    String version,
    String approver,
    Instant approvedAt,
    Thresholds thresholds,
    RecoveryThresholds recovery,
    String contentHash) {
  /** The day of a submission is the day in Vietnam (PRD-001 FR-040). */
  public static final ZoneId SUBMISSION_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  /** The age from which a person may open an account. */
  public static final int ADULT_AGE = 18;

  /** The nationality of a Vietnamese citizen, ISO 3166-1 alpha-3. */
  public static final Set<String> CITIZEN = Set.of("VNM");

  /** After this many captures without a pass the check has failed (PRD-001 FR-025). */
  public static final int CAPTURES = 3;

  /**
   * The limits of the scores, all from 0 to 1.
   *
   * @param facePass from this likeness the faces match
   * @param faceReview below this likeness they do not; between the two it is not certain
   * @param attackReview from this score a selfie may be an attack
   * @param attackReject from this score it is one
   * @param textConfidence below this the printed text was not read with certainty
   */
  public record Thresholds(
      double facePass,
      double faceReview,
      double attackReview,
      double attackReject,
      double textConfidence) {
    /** Refuses limits that are out of range or in the wrong order. */
    public Thresholds {
      if (!score(faceReview) || !score(facePass) || faceReview > facePass) {
        throw new IllegalStateException("the face thresholds are not two scores in order");
      }
      if (!score(attackReview) || !score(attackReject) || attackReview > attackReject) {
        throw new IllegalStateException("the attack thresholds are not two scores in order");
      }
      if (!score(textConfidence)) {
        throw new IllegalStateException("the text threshold is not a score");
      }
    }

    private static boolean score(double value) {
      return value >= 0 && value <= 1;
    }
  }

  /**
   * The limits of the two face matches of a recovery (PRD-005 FR-013).
   *
   * @param chip the new selfie against the portrait of the chip
   * @param onboarding the new selfie against the selfie of the onboarding
   */
  public record RecoveryThresholds(Likeness chip, Likeness onboarding) {}

  /**
   * The limits of one face match.
   *
   * @param pass from this likeness the faces match
   * @param review below this likeness they do not; between the two it is not certain
   */
  public record Likeness(double pass, double review) {
    /** Refuses limits that are out of range or in the wrong order. */
    public Likeness {
      if (review < 0 || pass > 1 || review > pass) {
        throw new IllegalStateException("the face thresholds are not two scores in order");
      }
    }
  }

  /** Refuses a policy without a version or a recorded approval. */
  public EkycPolicy {
    if (version.isBlank() || version.length() > 40) {
      throw new IllegalStateException("the policy has no version");
    }
    if (approver.isBlank()) {
      throw new IllegalStateException("policy " + version + " has no recorded approval");
    }
  }
}
