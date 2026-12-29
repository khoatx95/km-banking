package com.kbi.screening.application.service;

import com.kbi.screening.application.model.Delivery;
import com.kbi.screening.application.port.in.CommandUseCase;
import com.kbi.screening.application.port.out.AuditTrail;
import com.kbi.screening.application.port.out.Events;
import com.kbi.screening.application.port.out.IdentityHashes;
import com.kbi.screening.application.port.out.Inbox;
import com.kbi.screening.application.port.out.RetentionRepository;
import com.kbi.screening.application.port.out.Screenings;
import com.kbi.screening.application.port.out.Signals;
import com.kbi.screening.application.port.out.UnitOfWork;
import com.kbi.screening.domain.AuditFact;
import com.kbi.screening.domain.Retention;
import com.kbi.screening.domain.Screening;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The commands and statuses of onboarding, each event once. Other services are called outside the
 * transaction; a repeated command publishes the stored result again.
 */
public class CommandService implements CommandUseCase {
  private static final String SERVICE = "screening";
  private static final Set<String> FINAL =
      Set.of("COMPLETED", "REJECTED", "EXPIRED", "CANCELLED", "FAILED");

  private final Ports ports;
  private final Searches searches;
  private final Matching matching;

  /** What the command service stores and publishes through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Screenings screenings,
      Events events,
      IdentityHashes hashes,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {}

  /** Creates the command service from its collaborators. */
  public CommandService(Ports ports, Searches searches, Matching matching) {
    this.ports = ports;
    this.searches = searches;
    this.matching = matching;
  }

  @Override
  public void screen(Delivery delivery, UUID commandId) {
    UUID applicationId = delivery.applicationId();
    Optional<Screening> stored =
        ports.unitOfWork().execute(() -> ports.screenings().answering(applicationId, commandId));
    if (stored.isPresent()) {
      once(delivery, () -> ports.events().screeningCompleted(stored.get()));
      return;
    }
    Optional<Searches.Findings> found = searches.search(applicationId, commandId);
    if (found.isEmpty()) {
      // No result is published: onboarding sends the command again (SAD-001 One owner for retries).
      ports.signals().screeningPostponed();
      return;
    }
    once(delivery, () -> complete(applicationId, commandId, found.get()));
  }

  @Override
  public void statusChanged(Delivery delivery, String status, boolean decided, Instant at) {
    once(
        delivery,
        () -> {
          UUID applicationId = delivery.applicationId();
          ports.hashes().statusApplied(applicationId, FINAL.contains(status), delivery.sequence());
          ports
              .retention()
              .statusApplied(
                  applicationId,
                  Retention.endOf(status, decided, at).orElse(null),
                  delivery.sequence());
        });
  }

  private void complete(UUID applicationId, UUID commandId, Searches.Findings found) {
    var policy = searches.policy();
    Screening screening =
        matching.screening(
            applicationId, commandId, found, policy.version(), policy.minimumScore());
    ports.screenings().save(screening);
    ports.events().screeningCompleted(screening);
    ports
        .audit()
        .write(
            new AuditFact(
                SERVICE,
                "applicant-screened",
                screening.outcome().name(),
                List.copyOf(screening.reasonCodes()),
                screening.checkId().toString()),
            applicationId);
    ports.signals().screened(screening.outcome());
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
