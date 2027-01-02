package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Suspension;
import com.kbi.identity.domain.SuspensionCause;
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

  /** Whether the customer or support suspended the application since the moment. */
  boolean suspendedByOwnerSince(UUID applicationId, Instant since);

  /** Ends the open suspension of the cause, if there is one. */
  void end(UUID applicationId, SuspensionCause cause, Instant at);

  /** Ends every open suspension; only a replacement does this (PRD-005 FR-004). */
  void endAll(UUID applicationId, Instant at);
}
