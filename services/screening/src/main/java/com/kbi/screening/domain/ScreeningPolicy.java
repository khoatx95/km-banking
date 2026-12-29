package com.kbi.screening.domain;

import java.time.Instant;

/**
 * The approved thresholds of screening (SAD-001 Versioned policies).
 *
 * @param version the version of the file
 * @param approver who approved it
 * @param approvedAt when it was approved
 * @param minimumScore the score from which a watchlist entry counts as a possible match
 * @param contentHash SHA-256 of the file
 */
public record ScreeningPolicy(
    String version, String approver, Instant approvedAt, double minimumScore, String contentHash) {
  /** A policy that nobody approved, or that could match nothing, stops the service. */
  public ScreeningPolicy {
    if (version.isBlank() || approver.isBlank()) {
      throw new IllegalStateException("the screening policy names no version or no approver");
    }
    if (!(minimumScore > 0 && minimumScore <= 1)) {
      throw new IllegalStateException("the minimum score of the screening policy is not in (0, 1]");
    }
  }
}
