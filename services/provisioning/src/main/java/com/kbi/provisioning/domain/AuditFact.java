package com.kbi.provisioning.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** What an audit event states, in codes and references only (PRD-003 FR-016). */
public record AuditFact(
    String actor,
    String action,
    String outcome,
    List<String> reasonCodes,
    @Nullable String reference) {
  /** Keeps an unchangeable copy of the reason codes. */
  public AuditFact {
    reasonCodes = List.copyOf(reasonCodes);
  }

  /** A completed action without reason codes. */
  public static AuditFact done(String actor, String action) {
    return new AuditFact(actor, action, "COMPLETED", List.of(), null);
  }
}
