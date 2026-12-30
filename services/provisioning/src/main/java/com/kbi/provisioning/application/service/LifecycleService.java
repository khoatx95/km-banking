package com.kbi.provisioning.application.service;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.application.port.in.LifecycleUseCase;
import com.kbi.provisioning.application.port.out.AuditTrail;
import com.kbi.provisioning.application.port.out.Inbox;
import com.kbi.provisioning.application.port.out.RetentionRepository;
import com.kbi.provisioning.application.port.out.UnitOfWork;
import com.kbi.provisioning.domain.AuditFact;
import com.kbi.provisioning.domain.Retention;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Keeps the end of the record period of each application and its legal hold. */
public class LifecycleService implements LifecycleUseCase {
  private static final String SERVICE = "provisioning";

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
