package com.kbi.ekyc.application.service;

import com.kbi.ekyc.application.model.Delivery;
import com.kbi.ekyc.application.port.in.CommandUseCase;
import com.kbi.ekyc.application.port.out.AuditTrail;
import com.kbi.ekyc.application.port.out.Checks;
import com.kbi.ekyc.application.port.out.CustomerData;
import com.kbi.ekyc.application.port.out.Events;
import com.kbi.ekyc.application.port.out.Inbox;
import com.kbi.ekyc.application.port.out.RetentionRepository;
import com.kbi.ekyc.application.port.out.Signals;
import com.kbi.ekyc.application.port.out.UnitOfWork;
import com.kbi.ekyc.domain.Assessment;
import com.kbi.ekyc.domain.AuditFact;
import com.kbi.ekyc.domain.EkycCheck;
import com.kbi.ekyc.domain.EkycPolicy;
import com.kbi.ekyc.domain.Findings;
import com.kbi.ekyc.domain.Outcome;
import com.kbi.ekyc.domain.RefusedException;
import com.kbi.ekyc.domain.Retention;
import com.kbi.ekyc.domain.Verdict;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The commands and statuses of onboarding, each event once. Other services are called outside the
 * transaction; a repeated command publishes the stored result again.
 */
public class CommandService implements CommandUseCase {
  private static final String SERVICE = "ekyc";

  private final Ports ports;
  private final Examination examination;
  private final EkycPolicy policy;
  private final Clock clock;

  /** What the command service stores, publishes and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Checks checks,
      Events events,
      CustomerData customerData,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {}

  /** A judged capture, before the earlier ones are counted. */
  private record Judged(
      Verdict verdict, List<String> reasons, EkycCheck.@Nullable Evidence evidence) {}

  /** Creates the command service from its collaborators. */
  public CommandService(Ports ports, Examination examination, EkycPolicy policy, Clock clock) {
    this.ports = ports;
    this.examination = examination;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public void check(Delivery delivery, UUID commandId, Instant submittedAt) {
    UUID applicationId = delivery.applicationId();
    Optional<EkycCheck> stored =
        ports.unitOfWork().execute(() -> ports.checks().answering(applicationId, commandId));
    if (stored.isPresent()) {
      once(delivery, () -> ports.events().checkCompleted(stored.get()));
      return;
    }
    Judged judged;
    try {
      judged = judge(applicationId, commandId, submittedAt);
    } catch (RefusedException unavailable) {
      // No result is published: onboarding sends the command again (SAD-001 One owner for retries).
      ports.signals().checkPostponed();
      return;
    }
    once(delivery, () -> complete(applicationId, commandId, judged));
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

  private Judged judge(UUID applicationId, UUID commandId, Instant submittedAt) {
    Examination.Examined examined = examination.examine(applicationId, commandId);
    var chip = examined.chip();
    Findings findings = examined.findings();
    if (chip == null || findings == null) {
      return new Judged(Verdict.NOT_PASS, List.of(String.valueOf(examined.problem())), null);
    }
    LocalDate submitted = LocalDate.ofInstant(submittedAt, EkycPolicy.SUBMISSION_ZONE);
    Assessment assessed = Assessment.of(chip, findings, submitted, policy.thresholds());
    if (assessed.verdict() != Verdict.NOT_PASS) {
      // Written before the result, so that the screening service finds the data it asks for.
      ports.customerData().recordChip(applicationId, commandId, chip);
    }
    var text = findings.text();
    var scores =
        new EkycCheck.Scores(
            // A chip that is not authentic or was changed is not assessed at all.
            true,
            findings.faceScore(),
            findings.attackScore(),
            text == null ? null : text.confidence(),
            findings.modelVersions());
    return new Judged(
        assessed.verdict(),
        assessed.reasons(),
        new EkycCheck.Evidence(
            scores, policy.thresholds(), assessed.adult(), assessed.citizen(), null));
  }

  private void complete(UUID applicationId, UUID commandId, Judged judged) {
    int failedBefore = ports.checks().failedCaptures(applicationId);
    Outcome outcome = EkycCheck.outcome(judged.verdict(), judged.reasons(), failedBefore);
    var check =
        new EkycCheck(
            UUID.randomUUID(),
            applicationId,
            commandId,
            outcome,
            judged.reasons(),
            clock.instant(),
            policy.version(),
            judged.evidence(),
            null);
    ports.checks().save(check);
    ports.events().checkCompleted(check);
    ports
        .audit()
        .write(
            new AuditFact(
                SERVICE,
                "applicant-checked",
                outcome.name(),
                check.reasonCodes(),
                check.checkId().toString()),
            applicationId);
    ports.signals().checked(outcome);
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
