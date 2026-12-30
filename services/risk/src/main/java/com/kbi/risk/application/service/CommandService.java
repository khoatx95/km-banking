package com.kbi.risk.application.service;

import com.kbi.risk.application.model.Delivery;
import com.kbi.risk.application.port.in.CommandUseCase;
import com.kbi.risk.application.port.out.AuditTrail;
import com.kbi.risk.application.port.out.CheckSources;
import com.kbi.risk.application.port.out.Decisions;
import com.kbi.risk.application.port.out.Events;
import com.kbi.risk.application.port.out.Inbox;
import com.kbi.risk.application.port.out.RetentionRepository;
import com.kbi.risk.application.port.out.Signals;
import com.kbi.risk.application.port.out.UnitOfWork;
import com.kbi.risk.domain.AuditFact;
import com.kbi.risk.domain.Facts;
import com.kbi.risk.domain.RefusedException;
import com.kbi.risk.domain.Retention;
import com.kbi.risk.domain.RiskDecision;
import com.kbi.risk.domain.RiskPolicy;
import com.kbi.risk.domain.Verdict;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Decides for the commands of onboarding and applies its statuses, each event once. */
public class CommandService implements CommandUseCase {
  private static final String SERVICE = "risk";

  /** What the command service reads, stores, publishes and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      CheckSources sources,
      Decisions decisions,
      Events events,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {}

  private final Ports ports;
  private final RiskPolicy policy;
  private final Clock clock;

  /** Creates the service from its collaborators. */
  public CommandService(Ports ports, RiskPolicy policy, Clock clock) {
    this.ports = ports;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public void decide(
      Delivery delivery,
      UUID commandId,
      @Nullable UUID ekycCheckId,
      @Nullable UUID screeningCheckId) {
    UUID applicationId = delivery.applicationId();
    Optional<RiskDecision> stored =
        ports.unitOfWork().execute(() -> ports.decisions().answering(applicationId, commandId));
    if (stored.isPresent()) {
      once(delivery, () -> ports.events().decisionMade(stored.get()));
      return;
    }
    Facts facts;
    try {
      facts = read(applicationId, ekycCheckId, screeningCheckId);
    } catch (RefusedException unavailable) {
      // No decision is made: onboarding sends the command again (SAD-001 One owner for retries).
      ports.signals().decisionPostponed();
      return;
    }
    once(delivery, () -> record(applicationId, commandId, facts));
  }

  @Override
  public void statusChanged(Delivery delivery, String status, boolean decided, Instant at) {
    once(
        delivery,
        () ->
            ports
                .retention()
                .statusApplied(
                    delivery.applicationId(),
                    Retention.endOf(status, decided, at).orElse(null),
                    delivery.sequence()));
  }

  private Facts read(
      UUID applicationId, @Nullable UUID ekycCheckId, @Nullable UUID screeningCheckId) {
    var sources = ports.sources();
    var ekyc = ekycCheckId == null ? null : sources.ekyc(applicationId, ekycCheckId).orElse(null);
    var screening =
        screeningCheckId == null
            ? null
            : sources.screening(applicationId, screeningCheckId).orElse(null);
    return new Facts(ekyc, screening, sources.simOwner(applicationId));
  }

  private void record(UUID applicationId, UUID commandId, Facts facts) {
    Verdict verdict = policy.rules().decide(facts);
    var decision =
        new RiskDecision(
            UUID.randomUUID(),
            applicationId,
            commandId,
            facts,
            verdict,
            clock.instant(),
            policy.version());
    ports.decisions().save(decision);
    ports.events().decisionMade(decision);
    ports
        .audit()
        .write(
            new AuditFact(
                SERVICE,
                "application-decided",
                verdict.outcome().name(),
                verdict.reasonCodes(),
                decision.decisionId().toString()),
            applicationId);
    ports.signals().decided(verdict.outcome());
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
