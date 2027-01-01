package com.kbi.integration.application.service;

import com.kbi.integration.application.model.Delivery;
import com.kbi.integration.application.port.in.LifecycleUseCase;
import com.kbi.integration.application.port.out.AuditTrail;
import com.kbi.integration.application.port.out.Inbox;
import com.kbi.integration.application.port.out.RetentionRepository;
import com.kbi.integration.application.port.out.UnitOfWork;
import com.kbi.integration.domain.AuditFact;
import com.kbi.integration.domain.Retention;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Follows the end of applications and legal holds, from which erasure follows. */
public class LifecycleService implements LifecycleUseCase {
  private static final String SERVICE = "integration";

  private final UnitOfWork unitOfWork;
  private final Inbox inbox;
  private final RetentionRepository retention;
  private final AuditTrail audit;

  /** Creates the lifecycle service from its collaborators. */
  public LifecycleService(
      UnitOfWork unitOfWork, Inbox inbox, RetentionRepository retention, AuditTrail audit) {
    this.unitOfWork = unitOfWork;
    this.inbox = inbox;
    this.retention = retention;
    this.audit = audit;
  }

  @Override
  public void statusChanged(Delivery delivery, String status, boolean decided, Instant at) {
    once(
        delivery,
        () ->
            retention.statusApplied(
                delivery.applicationId(),
                Retention.endOf(status, decided, at).orElse(null),
                delivery.sequence()));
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
