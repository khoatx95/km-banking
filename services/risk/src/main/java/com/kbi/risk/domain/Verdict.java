package com.kbi.risk.domain;

import java.util.List;

/**
 * The outcome of the rules for some facts.
 *
 * @param outcome approve, review or reject
 * @param score the sum of the points of the weak signals
 * @param reasonCodes why it is not an approval, in neutral codes
 */
public record Verdict(Outcome outcome, int score, List<String> reasonCodes) {
  /** Keeps an unchangeable copy of the codes. */
  public Verdict {
    reasonCodes = List.copyOf(reasonCodes);
  }
}
