package com.kbi.risk.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One version of the rules and the score (PRD-001 FR-029, FR-031, FR-040). The same facts give the
 * same verdict: nothing else is read.
 *
 * @param faceComfort a likeness below this is a weak signal
 * @param attackComfort an attack score from this on is a weak signal
 * @param textComfort a text confidence below this is a weak signal
 * @param facePoints points of a weak face match
 * @param attackPoints points of a weak liveness result
 * @param textPoints points of a weakly read card
 * @param reviewScore from this score a person decides
 * @param rejectScore from this score the application is rejected
 */
public record Rules(
    double faceComfort,
    double attackComfort,
    double textComfort,
    int facePoints,
    int attackPoints,
    int textPoints,
    int reviewScore,
    int rejectScore) {
  private static final int MOST_CODES = 16;

  /** Refuses values that are not scores, negative points and limits in the wrong order. */
  public Rules {
    if (!score(faceComfort) || !score(attackComfort) || !score(textComfort)) {
      throw new IllegalStateException("a comfort level is not a score from 0 to 1");
    }
    if (facePoints < 0 || attackPoints < 0 || textPoints < 0) {
      throw new IllegalStateException("a signal has negative points");
    }
    if (reviewScore < 1 || rejectScore < reviewScore) {
      throw new IllegalStateException("the score limits are not two positive numbers in order");
    }
  }

  private static boolean score(double value) {
    return value >= 0 && value <= 1;
  }

  /** Decides from the facts alone. A missing input never gives an approval (FR-031). */
  public Verdict decide(Facts facts) {
    var reject = new ArrayList<String>();
    var review = new LinkedHashSet<String>();
    int total = ekyc(facts.ekyc(), reject, review);
    screening(facts.screening(), review);
    simOwner(facts.simOwner(), review);
    if (total >= reviewScore) {
      review.add("score-high");
    }
    return verdict(total, reject, list(review));
  }

  private Verdict verdict(int total, List<String> reject, List<String> review) {
    if (!reject.isEmpty()) {
      return new Verdict(Outcome.REJECT, total, reject);
    }
    if (total >= rejectScore) {
      return new Verdict(Outcome.REJECT, total, review);
    }
    return new Verdict(review.isEmpty() ? Outcome.APPROVE : Outcome.REVIEW, total, review);
  }

  private static List<String> list(LinkedHashSet<String> codes) {
    return codes.stream().limit(MOST_CODES).toList();
  }

  /** Adds what the eKYC facts say and returns the points of the weak signals. */
  private int ekyc(@Nullable EkycFacts ekyc, List<String> reject, LinkedHashSet<String> review) {
    if (ekyc == null) {
      review.add("input-ekyc-missing");
      return 0;
    }
    if (!ekyc.passed()) {
      review.add("ekyc-inconclusive");
    }
    EkycFacts.Scores scores = ekyc.scores();
    if (scores == null) {
      review.add("input-ekyc-missing");
      return 0;
    }
    person(scores, reject);
    return points(scores);
  }

  /** The rules of FR-040, which no score overrides. */
  private static void person(EkycFacts.Scores scores, List<String> reject) {
    if (!scores.adult()) {
      reject.add("under-age");
    }
    if (!scores.citizen()) {
      reject.add("not-citizen");
    }
  }

  private int points(EkycFacts.Scores scores) {
    return below(scores.faceScore(), faceComfort, facePoints)
        + from(scores.attackScore(), attackComfort, attackPoints)
        + below(scores.textConfidence(), textComfort, textPoints);
  }

  private static int below(@Nullable Double value, double comfort, int points) {
    return value == null || value < comfort ? points : 0;
  }

  private static int from(@Nullable Double value, double comfort, int points) {
    return value == null || value >= comfort ? points : 0;
  }

  private static void screening(@Nullable ScreeningFacts screening, LinkedHashSet<String> review) {
    if (screening == null) {
      review.add("input-screening-missing");
    } else if (screening.hit()) {
      review.add("screening-match");
      review.addAll(screening.reasonCodes());
    }
  }

  private static void simOwner(SimOwner simOwner, LinkedHashSet<String> review) {
    if (simOwner == SimOwner.MISMATCH) {
      review.add("sim-owner-mismatch");
    } else if (simOwner == SimOwner.UNAVAILABLE) {
      review.add("sim-owner-unavailable");
    }
  }
}
