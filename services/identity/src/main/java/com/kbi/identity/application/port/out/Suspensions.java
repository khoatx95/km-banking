package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Suspension;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The suspensions of credentials. There is no operation that ends one (PRD-005 FR-004). */
public interface Suspensions {
  /** The applications of the customer whose account is open: completed and not closed. */
  List<UUID> openAccounts(UUID subjectId);

  /**
   * Adds the suspension unless one of the same cause is open.
   *
   * @return whether it was added
   */
  boolean add(Suspension suspension, Instant at);

  /** Whether any suspension of the application is open. */
  boolean suspended(UUID applicationId);
}
