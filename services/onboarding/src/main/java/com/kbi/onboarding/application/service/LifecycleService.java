package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.Answer;
import com.kbi.onboarding.application.model.Delivery;
import com.kbi.onboarding.application.port.in.LifecycleUseCase;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.Inbox;
import com.kbi.onboarding.application.port.out.RetentionRepository;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.domain.AuditFact;
import com.kbi.onboarding.domain.Retention;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Follows the closing of accounts and legal holds, from which erasure follows. */
public class LifecycleService implements LifecycleUseCase {
  private static final String SERVICE = "onboarding";

  private final UnitOfWork unitOfWork;
  private final Inbox inbox;
  private final RetentionRepository retention;
  private final AuditTrail audit;
  private final ResultService results;

  /** Creates the lifecycle service from its collaborators. */
  public LifecycleService(
      UnitOfWork unitOfWork,
      Inbox inbox,
      RetentionRepository retention,
      AuditTrail audit,
      ResultService results) {
    this.unitOfWork = unitOfWork;
    this.inbox = inbox;
    this.retention = retention;
    this.audit = audit;
    this.results = results;
  }

  @Override
  public void accountClosed(Delivery delivery, LocalDate closedOn, @Nullable Answer answer) {
    once(
        delivery,
        () -> {
          retention.closed(delivery.applicationId(), Retention.endAfterClosing(closedOn));
          if (answer != null) {
            results.apply(delivery, answer);
          }
        });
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
