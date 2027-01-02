package com.kbi.review.application.service;

import com.kbi.review.application.model.Delivery;
import com.kbi.review.application.port.in.RecoveryCaseUseCase;
import com.kbi.review.application.port.out.AuditTrail;
import com.kbi.review.application.port.out.CaseSteps;
import com.kbi.review.application.port.out.Cases;
import com.kbi.review.application.port.out.Events;
import com.kbi.review.application.port.out.Inbox;
import com.kbi.review.application.port.out.RecoveryRecords;
import com.kbi.review.application.port.out.Signals;
import com.kbi.review.application.port.out.UnitOfWork;
import com.kbi.review.domain.AuditFact;
import com.kbi.review.domain.CaseStatus;
import com.kbi.review.domain.RecoveryReview;
import com.kbi.review.domain.Retention;
import com.kbi.review.domain.ReviewCase;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The cases about recoveries. A new command about a recovery closes the case that still waits, so
 * that two people always decide with the newest reasons in view, such as an objection.
 */
public class RecoveryCaseService implements RecoveryCaseUseCase {
  private static final String SERVICE = "review";

  private final Ports ports;
  private final Clock clock;

  /** What the service stores, publishes and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Cases cases,
      CaseSteps steps,
      Events events,
      RecoveryRecords recoveries,
      AuditTrail audit,
      Signals signals) {}

  /** Creates the service from its collaborators. */
  public RecoveryCaseService(Ports ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public void openCase(
      Delivery delivery, UUID commandId, RecoveryReview recovery, List<String> reasons) {
    once(
        delivery,
        () -> {
          Optional<ReviewCase> stored =
              ports.cases().answering(delivery.applicationId(), commandId);
          if (stored.isPresent()) {
            publishAgain(stored.get());
          } else if (!ports.recoveries().ended(recovery.recoveryId())) {
            ports.cases().waitingFor(recovery.recoveryId()).forEach(this::close);
            open(
                ReviewCase.openRecovery(
                    delivery.applicationId(), commandId, recovery, reasons, clock.instant()));
          }
        });
  }

  @Override
  public void changed(Delivery delivery, UUID recoveryId, String status, Instant at) {
    once(
        delivery,
        () -> {
          boolean ended = Retention.recoveryEnded(status);
          ports
              .recoveries()
              .statusApplied(
                  recoveryId,
                  delivery.applicationId(),
                  ended,
                  Retention.endOfRecovery(status, at).orElse(null),
                  delivery.sequence());
          // Statuses come in their order, as the events of one application do.
          if (ended) {
            ports.cases().waitingFor(recoveryId).forEach(this::close);
          }
        });
  }

  private void publishAgain(ReviewCase stored) {
    if (stored.status() == CaseStatus.DECIDED) {
      ports.events().caseDecided(stored);
    }
  }

  private void open(ReviewCase opened) {
    ports.cases().open(opened);
    record(opened, "case-opened", opened.riskReasons());
    ports.signals().opened();
  }

  private void close(ReviewCase waiting) {
    ports.steps().released(waiting.caseId(), clock.instant());
    ports.steps().status(waiting.caseId(), CaseStatus.CLOSED, clock.instant());
    record(waiting, "case-closed", List.of());
  }

  private void record(ReviewCase changed, String action, List<String> reasons) {
    ports
        .audit()
        .write(
            new AuditFact(SERVICE, action, "COMPLETED", reasons, changed.caseId().toString()),
            changed.applicationId());
  }

  private void once(Delivery delivery, Runnable effect) {
    ports
        .unitOfWork()
        .execute(() -> {
          boolean first = ports.inbox().firstTime(delivery.eventId());
          if (first) {
            effect.run();
          }
          return first;
        });
  }
}
