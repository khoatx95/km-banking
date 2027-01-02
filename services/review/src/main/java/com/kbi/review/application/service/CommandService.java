package com.kbi.review.application.service;

import com.kbi.review.application.model.Delivery;
import com.kbi.review.application.model.RiskFindings;
import com.kbi.review.application.port.in.CommandUseCase;
import com.kbi.review.application.port.out.AuditTrail;
import com.kbi.review.application.port.out.CaseSteps;
import com.kbi.review.application.port.out.Cases;
import com.kbi.review.application.port.out.Events;
import com.kbi.review.application.port.out.Findings;
import com.kbi.review.application.port.out.Inbox;
import com.kbi.review.application.port.out.RetentionRepository;
import com.kbi.review.application.port.out.Signals;
import com.kbi.review.application.port.out.UnitOfWork;
import com.kbi.review.domain.AuditFact;
import com.kbi.review.domain.CaseStatus;
import com.kbi.review.domain.RefusedException;
import com.kbi.review.domain.Retention;
import com.kbi.review.domain.ReviewCase;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Opens cases for the commands of onboarding and applies its statuses, each event once. */
public class CommandService implements CommandUseCase {
  private static final String SERVICE = "review";

  // No case of an application in one of these is still wanted.
  private static final Set<String> ENDED =
      Set.of("COMPLETED", "REJECTED", "EXPIRED", "CANCELLED", "FAILED");

  /** What the command service reads, stores, publishes and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Cases cases,
      CaseSteps steps,
      Findings findings,
      Events events,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {}

  private final Ports ports;
  private final Clock clock;

  /** Creates the service from its collaborators. */
  public CommandService(Ports ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public void openCase(Delivery delivery, UUID commandId, @Nullable UUID decisionId) {
    UUID applicationId = delivery.applicationId();
    Optional<ReviewCase> stored =
        ports.unitOfWork().execute(() -> ports.cases().answering(applicationId, commandId));
    if (stored.isPresent()) {
      once(delivery, () -> publishAgain(stored.get()));
      return;
    }
    List<String> reasons;
    try {
      reasons = riskReasons(applicationId, decisionId);
    } catch (RefusedException unavailable) {
      // No case is opened: onboarding sends the command again (SAD-001 One owner for retries).
      ports.signals().casePostponed();
      return;
    }
    once(
        delivery,
        () ->
            open(ReviewCase.open(applicationId, commandId, decisionId, reasons, clock.instant())));
  }

  @Override
  public void statusChanged(Delivery delivery, String status, boolean decided, Instant at) {
    once(
        delivery,
        () -> {
          ports
              .retention()
              .statusApplied(
                  delivery.applicationId(),
                  Retention.endOf(status, decided, at).orElse(null),
                  delivery.sequence());
          if (ENDED.contains(status)) {
            // A case about a recovery belongs to an application that has long ended.
            ports.cases().waiting(delivery.applicationId()).stream()
                .filter(found -> found.recovery() == null)
                .forEach(this::close);
          }
        });
  }

  private List<String> riskReasons(UUID applicationId, @Nullable UUID decisionId) {
    if (decisionId == null) {
      return List.of();
    }
    return ports
        .findings()
        .risk(applicationId, decisionId)
        .map(RiskFindings::reasonCodes)
        .orElse(List.of());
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
