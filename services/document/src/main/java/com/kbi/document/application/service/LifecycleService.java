package com.kbi.document.application.service;

import com.kbi.document.application.model.Delivery;
import com.kbi.document.application.port.in.LifecycleUseCase;
import com.kbi.document.application.port.out.ApplicationKeys;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.Inbox;
import com.kbi.document.application.port.out.RecoveryRecords;
import com.kbi.document.application.port.out.RetentionRepository;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.AuditFact;
import com.kbi.document.domain.Retention;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Follows the closing of accounts and legal holds, from which erasure follows. */
public class LifecycleService implements LifecycleUseCase {
  private static final String SERVICE = "document";
  private static final Set<String> FINAL =
      Set.of("COMPLETED", "REJECTED", "EXPIRED", "CANCELLED", "FAILED");

  private final UnitOfWork unitOfWork;
  private final Inbox inbox;
  private final RetentionRepository retention;
  private final AuditTrail audit;
  private final ApplicationKeys keys;
  private final RecoveryRecords recoveries;

  /** Creates the lifecycle service from its collaborators. */
  public LifecycleService(
      UnitOfWork unitOfWork,
      Inbox inbox,
      RetentionRepository retention,
      AuditTrail audit,
      ApplicationKeys keys,
      RecoveryRecords recoveries) {
    this.unitOfWork = unitOfWork;
    this.inbox = inbox;
    this.retention = retention;
    this.audit = audit;
    this.keys = keys;
    this.recoveries = recoveries;
  }

  @Override
  public void statusChanged(Delivery delivery, String status, boolean decided, Instant at) {
    once(
        delivery,
        () -> {
          UUID applicationId = delivery.applicationId();
          keys.statusApplied(applicationId, FINAL.contains(status), delivery.sequence());
          retention.statusApplied(
              applicationId,
              Retention.endOf(status, decided, at).orElse(null),
              delivery.sequence());
        });
  }

  @Override
  public void accountClosed(Delivery delivery, LocalDate closedOn) {
    once(
        delivery,
        () -> retention.closed(delivery.applicationId(), Retention.endAfterClosing(closedOn)));
  }

  @Override
  public void legalHoldChanged(Delivery delivery, UUID requestId, boolean placed) {
    once(
        delivery,
        () -> {
          if (retention.hold(delivery.applicationId(), placed, delivery.sequence())) {
            audit.write(
                new AuditFact(
                    SERVICE,
                    "legal-hold-applied",
                    "COMPLETED",
                    List.of(placed ? "PLACE" : "LIFT"),
                    requestId.toString()),
                delivery.applicationId());
          }
        });
  }

  @Override
  public void recoveryChanged(Delivery delivery, UUID recoveryId, String status, Instant at) {
    once(
        delivery,
        () ->
            recoveries.statusApplied(
                recoveryId,
                delivery.applicationId(),
                Retention.endOfRecovery(status, at).orElse(null),
                delivery.sequence()));
  }

  private void once(Delivery delivery, Runnable effect) {
    unitOfWork.execute(() -> {
      boolean first = inbox.firstTime(delivery.eventId());
      if (first) {
        effect.run();
      }
      return first;
    });
  }
}
