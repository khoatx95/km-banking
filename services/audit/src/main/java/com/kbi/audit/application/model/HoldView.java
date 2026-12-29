package com.kbi.audit.application.model;

import com.kbi.audit.domain.LegalHoldRequest;
import java.util.Set;

/** A request with the services that have applied it and those still awaited. */
public record HoldView(LegalHoldRequest request, Set<String> applied, Set<String> awaited) {
  /** Creates the hold view from its collaborators. */
  public HoldView {
    applied = Set.copyOf(applied);
    awaited = Set.copyOf(awaited);
  }

  /** A hold counts as placed or lifted when every service has applied it (SAD-003). */
  public String status() {
    if (request.confirmed() == null) {
      return "PENDING_CONFIRMATION";
    }
    return awaited.isEmpty() ? "IN_EFFECT" : "PENDING_SERVICES";
  }
}
