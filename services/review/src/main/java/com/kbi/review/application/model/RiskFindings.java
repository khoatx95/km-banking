package com.kbi.review.application.model;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the rules decided and from what. */
public record RiskFindings(
    String outcome,
    int score,
    List<String> reasonCodes,
    String policyVersion,
    @Nullable UUID ekycCheckId,
    @Nullable UUID screeningCheckId,
    String simOwner) {
  /** Keeps an unchangeable copy of the codes. */
  public RiskFindings {
    reasonCodes = List.copyOf(reasonCodes);
  }
}
