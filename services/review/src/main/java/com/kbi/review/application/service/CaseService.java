package com.kbi.review.application.service;

import com.kbi.review.application.port.in.CaseUseCase;
import com.kbi.review.application.port.out.AuditTrail;
import com.kbi.review.application.port.out.CaseSteps;
import com.kbi.review.application.port.out.Cases;
import com.kbi.review.application.port.out.Events;
import com.kbi.review.application.port.out.Signals;
import com.kbi.review.application.port.out.UnitOfWork;
import com.kbi.review.domain.AuditFact;
import com.kbi.review.domain.Outcome;
import com.kbi.review.domain.Proposal;
import com.kbi.review.domain.Reason;
import com.kbi.review.domain.Refusal;
import com.kbi.review.domain.RefusedException;
import com.kbi.review.domain.ReviewCase;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** What reviewers do with a case, each step under the lock of the case. */
public class CaseService implements CaseUseCase {
  /** What the case service stores, publishes and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Cases cases,
      CaseSteps steps,
      Events events,
      AuditTrail audit,
      Signals signals) {}

  private final Ports ports;
  private final Clock clock;

  /** Creates the service from its collaborators. */
  public CaseService(Ports ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public ReviewCase claim(UUID caseId, String reviewer) {
    return locked(
        caseId,
        found -> {
          ReviewCase held = found.claim(reviewer);
          // Claiming a case that one holds already changes nothing.
          if (found.assignee() == null) {
            ports.steps().assigned(caseId, reviewer, clock.instant());
            record(held, reviewer, "case-assigned", List.of());
          }
          return held;
        });
  }

  @Override
  public ReviewCase release(UUID caseId, String reviewer) {
    return locked(
        caseId,
        found -> {
          ReviewCase free = found.release(reviewer);
          ports.steps().released(caseId, clock.instant());
          record(free, reviewer, "case-released", List.of());
          return free;
        });
  }

  @Override
  public ReviewCase propose(UUID caseId, String reviewer, Outcome outcome, Reason reason) {
    if (reason.outcome() != outcome) {
      throw new RefusedException(Refusal.UNREADABLE);
    }
    return locked(
        caseId,
        found -> {
          ReviewCase proposed = found.propose(reviewer, reason, clock.instant());
          Proposal proposal = Objects.requireNonNull(proposed.proposal(), "proposal");
          ports.steps().proposed(caseId, proposal);
          ports.steps().released(caseId, proposal.proposedAt());
          ports.steps().status(caseId, proposed.status(), proposal.proposedAt());
          record(proposed, reviewer, "case-proposed", List.of(reason.code()));
          return proposed;
        });
  }

  @Override
  public ReviewCase answer(UUID caseId, String reviewer, boolean agreed) {
    return locked(
        caseId,
        found -> {
          ReviewCase answered = found.answer(reviewer, agreed);
          var now = clock.instant();
          ports.steps().answered(caseId, reviewer, agreed, now);
          ports.steps().released(caseId, now);
          ports.steps().status(caseId, answered.status(), now);
          Proposal proposal = Objects.requireNonNull(found.proposal(), "proposal");
          if (agreed) {
            ports.events().caseDecided(answered);
            ports.signals().decided(proposal.reason().outcome(), found.decidedInTime(now));
          }
          record(
              answered,
              reviewer,
              agreed ? "case-decided" : "case-sent-back",
              List.of(proposal.reason().code()));
          return answered;
        });
  }

  private ReviewCase locked(UUID caseId, UnaryOperator<ReviewCase> step) {
    return ports
        .unitOfWork()
        .execute(() ->
            step.apply(
                ports
                    .cases()
                    .lock(caseId)
                    .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN))));
  }

  private void record(ReviewCase changed, String actor, String action, List<String> reasons) {
    ports
        .audit()
        .write(
            new AuditFact(actor, action, "COMPLETED", reasons, changed.caseId().toString()),
            changed.applicationId());
  }
}
