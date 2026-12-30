package com.kbi.notification.application.service;

import com.kbi.notification.application.model.Delivery;
import com.kbi.notification.application.port.in.LifecycleUseCase;
import com.kbi.notification.application.port.out.AuditTrail;
import com.kbi.notification.application.port.out.Inbox;
import com.kbi.notification.application.port.out.RetentionRepository;
import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.domain.AuditFact;
import com.kbi.notification.domain.Retention;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Follows the closing of accounts and legal holds, from which erasure follows. */
public class LifecycleService implements LifecycleUseCase {
  private static final String SERVICE = "notification";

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
