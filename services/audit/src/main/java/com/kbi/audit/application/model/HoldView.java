package com.kbi.audit.application.model;

import com.kbi.audit.domain.HoldStatus;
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
      return HoldStatus.PENDING_CONFIRMATION.name();
    }
    return (awaited.isEmpty() ? HoldStatus.IN_EFFECT : HoldStatus.PENDING_SERVICES).name();
  }
}
