package com.kbi.audit.application.port.out;

import com.kbi.audit.application.model.HoldPosition;
import com.kbi.audit.domain.HoldChange;
import com.kbi.audit.domain.HoldStatus;
import com.kbi.audit.domain.LegalHoldRequest;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Requests for legal holds and the services that applied them. */
public interface LegalHoldRepository {
  /** The request with this ID. */
  Optional<LegalHoldRequest> find(UUID id);

  /** The unconfirmed request for this change of an application. */
  Optional<LegalHoldRequest> pending(UUID applicationId, HoldChange change);

  /**
   * At most {@code limit} requests of the status after the position, the oldest first. A request is
   * in effect when each of the {@code holders} has applied it.
   */
  List<LegalHoldRequest> list(
      HoldStatus status, Set<String> holders, @Nullable HoldPosition after, int limit);

  /** Stores a new request. */
  void insert(LegalHoldRequest request);

  /** Stores the confirmation of a request. */
  void confirm(LegalHoldRequest request);

  /** Notes that a service applied a request. */
  void applied(UUID requestId, String service);

  /** The services that applied a request. */
  Set<String> appliedBy(UUID requestId);
}
