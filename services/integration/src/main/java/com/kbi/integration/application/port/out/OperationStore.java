package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.StoredOperation;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The operations performed; never the data sent or received. */
public interface OperationStore {
  /**
   * Remembers an operation before the provider is called. Returns false when an operation that is
   * not safe to repeat already has the caller's reference.
   */
  boolean start(StoredOperation operation);

  /** Records the outcome of a running operation; false when it has one already. */
  boolean finish(StoredOperation operation, Reply<?> reply, Duration took);

  /** The operation of the caller's reference. */
  Optional<StoredOperation> find(Operation operation, String caller, String reference);

  /** The operation that the provider knows under its own reference. */
  Optional<StoredOperation> findByProviderReference(
      Operation operation, String provider, String providerReference);

  /** Running operations started before the time, locked for this transaction. */
  List<StoredOperation> startedBefore(Instant time);
}
