package com.kbi.ekyc.domain;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What one capture shows (PRD-001 FR-023, FR-024, FR-040). Age and citizenship are reported, not
 * judged: the risk rules reject (FR-040).
 *
 * @param verdict whether the capture passed
 * @param reasons why it did not, or what is not certain
 * @param adult whether the applicant is 18 or over on the day of submission
 * @param citizen whether the applicant is a Vietnamese citizen
 */
public record Assessment(Verdict verdict, List<String> reasons, boolean adult, boolean citizen) {
  /** Keeps an unchangeable copy of the reasons. */
  public Assessment {
    reasons = List.copyOf(reasons);
  }

  /** Judges a capture against the approved thresholds on the day of submission. */
  public static Assessment of(
      ChipData chip, Findings found, LocalDate submitted, EkycPolicy.Thresholds limits) {
    List<String> failed = new ArrayList<>();
    List<String> uncertain = new ArrayList<>();
    document(chip, found, submitted, failed);
    registry(chip, found, failed, uncertain);
    text(chip, found.text(), limits, failed, uncertain);
    face(found, limits, failed, uncertain);
    boolean adult = !submitted.isBefore(chip.dateOfBirth().plusYears(EkycPolicy.ADULT_AGE));
    boolean citizen = EkycPolicy.CITIZEN.contains(chip.nationality());
    if (!failed.isEmpty()) {
      return new Assessment(Verdict.NOT_PASS, failed, adult, citizen);
    }
    Verdict verdict = uncertain.isEmpty() ? Verdict.PASS : Verdict.INCONCLUSIVE;
    return new Assessment(verdict, uncertain, adult, citizen);
  }

  private static void document(
      ChipData chip, Findings found, LocalDate submitted, List<String> failed) {
    if (!found.chipAuthentic()) {
      failed.add("chip-not-authentic");
    }
    if (chip.dateOfExpiry().isBefore(submitted)) {
      failed.add("document-expired");
    }
  }

  private static void registry(
      ChipData chip, Findings found, List<String> failed, List<String> uncertain) {
    Registered registered = found.registered();
    if (!found.nationalIdAsked()) {
      uncertain.add("national-id-not-consented");
    } else if (registered == null) {
      failed.add("identity-not-found");
    } else if (!same(chip.fullName(), registered.fullName())
        || !chip.dateOfBirth().equals(registered.dateOfBirth())) {
      failed.add("national-id-mismatch");
    }
  }

  private static void text(
      ChipData chip,
      @org.jspecify.annotations.Nullable CardText text,
      EkycPolicy.Thresholds limits,
      List<String> failed,
      List<String> uncertain) {
    if (text == null) {
      failed.add("card-not-readable");
    } else if (text.confidence() < limits.textConfidence()) {
      uncertain.add("card-text-uncertain");
    } else if (!chip.identityNumber().equals(text.identityNumber())
        || !same(chip.fullName(), text.fullName())) {
      failed.add("card-text-mismatch");
    }
  }

  private static void face(
      Findings found, EkycPolicy.Thresholds limits, List<String> failed, List<String> uncertain) {
    Double attack = found.attackScore();
    if (attack == null || attack >= limits.attackReject()) {
      failed.add("presentation-attack");
    } else if (attack >= limits.attackReview()) {
      uncertain.add("liveness-uncertain");
    }
    Double likeness = found.faceScore();
    if (likeness == null || likeness < limits.faceReview()) {
      failed.add("face-mismatch");
    } else if (likeness < limits.facePass()) {
      uncertain.add("face-match-uncertain");
    }
  }

  /** Names are compared without regard to case, spacing or how the accents are encoded. */
  private static boolean same(String one, String other) {
    return normal(one).equals(normal(other));
  }

  private static String normal(String name) {
    return Normalizer.normalize(name, Normalizer.Form.NFC)
        .strip()
        .replaceAll("\\s+", " ")
        .toUpperCase(Locale.ROOT);
  }
}
