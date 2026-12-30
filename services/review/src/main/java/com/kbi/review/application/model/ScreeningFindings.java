package com.kbi.review.application.model;

import java.util.List;

/** What the screening found. */
public record ScreeningFindings(String outcome, List<String> reasonCodes, List<Match> matches) {
  /** One possible match, without any data of a person. */
  public record Match(String source, String list, String listVersion, double score, String topic) {}

  /** Keeps unchangeable copies. */
  public ScreeningFindings {
    reasonCodes = List.copyOf(reasonCodes);
    matches = List.copyOf(matches);
  }
}
