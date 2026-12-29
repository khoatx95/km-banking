package com.kbi.audit.application.port.out;

import com.kbi.audit.domain.HoldChange;
import com.kbi.audit.domain.LegalHoldRequest;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Requests for legal holds and the services that applied them. */
public interface LegalHoldRepository {
  /** The request with this ID. */
  Optional<LegalHoldRequest> find(UUID id);

  /** The unconfirmed request for this change of an application. */
  Optional<LegalHoldRequest> pending(UUID applicationId, HoldChange change);

  /** Stores a new request. */
  void insert(LegalHoldRequest request);

  /** Stores the confirmation of a request. */
  void confirm(LegalHoldRequest request);

  /** Notes that a service applied a request. */
  void applied(UUID requestId, String service);

  /** The services that applied a request. */
  Set<String> appliedBy(UUID requestId);
}
