package com.kbi.integration.application.service;

import com.kbi.integration.application.port.in.ResolveStaleUseCase;
import com.kbi.integration.application.port.out.OperationStore;
import com.kbi.integration.application.port.out.UnitOfWork;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.StoredOperation;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * An operation that still runs long after every total limit belongs to a process that stopped. Its
 * outcome is unknown, and it gets its audit entry (SAD-002 Unknown outcomes).
 */
public class StaleService implements ResolveStaleUseCase {
  private static final Duration STALE_AFTER = Duration.ofSeconds(60);

  private final UnitOfWork unitOfWork;
  private final OperationStore operations;
  private final ProviderCalls calls;
  private final Clock clock;

  /** Creates the service from its collaborators. */
  public StaleService(
      UnitOfWork unitOfWork, OperationStore operations, ProviderCalls calls, Clock clock) {
    this.unitOfWork = unitOfWork;
    this.operations = operations;
    this.calls = calls;
    this.clock = clock;
  }

  @Override
  public int resolveStale() {
    return unitOfWork.execute(() -> {
      List<StoredOperation> stale = operations.startedBefore(clock.instant().minus(STALE_AFTER));
      for (StoredOperation operation : stale) {
        calls.record(
            operation,
            Reply.without(Outcome.OUTCOME_UNKNOWN, "process-stopped", 0, null),
            Duration.between(operation.startedAt(), clock.instant()));
      }
      return stale.size();
    });
  }
}
