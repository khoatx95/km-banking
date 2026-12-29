package com.kbi.audit.application.model;

import java.util.Set;
import java.util.UUID;

/** An application that some services have not erased in time (NFR-007). */
public record OverdueErasure(UUID applicationId, Set<String> missing) {
  /** Creates the overdue erasure from its collaborators. */
  public OverdueErasure {
    missing = Set.copyOf(missing);
  }
}
