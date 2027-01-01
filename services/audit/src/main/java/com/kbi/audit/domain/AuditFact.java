package com.kbi.audit.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** What an entry states, in codes and references only (PRD-003 FR-016). */
public record AuditFact(
    String actor,
    String action,
    String outcome,
    List<String> reasonCodes,
    @Nullable String ruleVersion,
    @Nullable String reference) {
  /** Normalizes the values. */
  public AuditFact {
    reasonCodes = List.copyOf(reasonCodes);
  }
}
