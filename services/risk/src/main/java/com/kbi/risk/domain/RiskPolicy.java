package com.kbi.risk.domain;

import java.time.Instant;

/**
 * One approved version of the rules (PRD-001 FR-041, SAD-001 Versioned policies).
 *
 * @param version the version of the file
 * @param approver who approved it
 * @param approvedAt when
 * @param rules the rules and the score
 * @param contentHash SHA-256 of the file
 */
public record RiskPolicy(
    String version, String approver, Instant approvedAt, Rules rules, String contentHash) {
  /** Refuses a policy without a version or a recorded approval. */
  public RiskPolicy {
    if (version.isBlank() || version.length() > 40) {
      throw new IllegalStateException("the policy has no version");
    }
    if (approver.isBlank()) {
      throw new IllegalStateException("policy " + version + " has no recorded approval");
    }
  }
}
