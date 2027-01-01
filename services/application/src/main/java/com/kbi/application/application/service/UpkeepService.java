package com.kbi.application.application.service;

import com.kbi.application.application.port.in.CheckpointUseCase;
import com.kbi.application.application.port.in.CleanUpUseCase;
import com.kbi.application.application.port.out.AuditTrail;
import com.kbi.application.application.port.out.MessageHousekeeping;
import com.kbi.application.application.port.out.UnitOfWork;
import java.time.Clock;
import java.time.Duration;

/** The checkpoint of the audit events, and the deletion of old bookkeeping. */
public class UpkeepService implements CheckpointUseCase, CleanUpUseCase {
  private static final Duration INBOX_KEPT = Duration.ofDays(14);
  private static final Duration OUTBOX_KEPT = Duration.ofDays(7);

  private final UnitOfWork unitOfWork;
  private final AuditTrail audit;
  private final MessageHousekeeping housekeeping;
  private final Clock clock;

  /** Creates the upkeep service from its collaborators. */
  public UpkeepService(
      UnitOfWork unitOfWork, AuditTrail audit, MessageHousekeeping housekeeping, Clock clock) {
    this.unitOfWork = unitOfWork;
    this.audit = audit;
    this.housekeeping = housekeeping;
    this.clock = clock;
  }

  @Override
  public void checkpoint() {
    unitOfWork.execute(() -> {
      audit.checkpoint();
      return true;
    });
  }

  @Override
  public void cleanUp() {
    unitOfWork.execute(() -> {
      housekeeping.forgetProcessedBefore(clock.instant().minus(INBOX_KEPT));
      housekeeping.forgetPublishedBefore(clock.instant().minus(OUTBOX_KEPT));
      housekeeping.forgetKeysOfErased();
      return true;
    });
  }
}
