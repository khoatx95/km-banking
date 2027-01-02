package com.kbi.ekyc.application.service;

import com.kbi.ekyc.application.model.Delivery;
import com.kbi.ekyc.application.port.in.RecoveryCheckUseCase;
import com.kbi.ekyc.application.port.out.AuditTrail;
import com.kbi.ekyc.application.port.out.Checks;
import com.kbi.ekyc.application.port.out.Events;
import com.kbi.ekyc.application.port.out.Inbox;
import com.kbi.ekyc.application.port.out.RecoveryRecords;
import com.kbi.ekyc.application.port.out.Signals;
import com.kbi.ekyc.application.port.out.UnitOfWork;
import com.kbi.ekyc.domain.AuditFact;
import com.kbi.ekyc.domain.EkycCheck;
import com.kbi.ekyc.domain.EkycPolicy;
import com.kbi.ekyc.domain.Outcome;
import com.kbi.ekyc.domain.RecoveryAssessment;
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
 * The check of a recovery, each command once. As for onboarding, nothing is published while a
 * system cannot be used: identity sends the command again.
 */
public class RecoveryService implements RecoveryCheckUseCase {
  private static final String SERVICE = "ekyc";

  private final Ports ports;
  private final RecoveryExamination examination;
  private final EkycPolicy policy;
  private final Clock clock;

  /** What the service stores, publishes and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Checks checks,
      Events events,
      RecoveryRecords recoveries,
      AuditTrail audit,
      Signals signals) {}

  /** A judged capture, before the earlier ones are counted. */
  private record Judged(
      Verdict verdict, List<String> reasons, EkycCheck.@Nullable Evidence evidence) {}

  /** Creates the service from its collaborators. */
  public RecoveryService(
      Ports ports, RecoveryExamination examination, EkycPolicy policy, Clock clock) {
    this.ports = ports;
    this.examination = examination;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public void check(Delivery delivery, UUID recoveryId, UUID commandId, Instant submittedAt) {
    UUID applicationId = delivery.applicationId();
    Optional<EkycCheck> stored =
        ports.unitOfWork().execute(() -> ports.checks().answering(applicationId, commandId));
    if (stored.isPresent()) {
      once(delivery, () -> ports.events().recoveryChecked(stored.get()));
      return;
    }
    Judged judged;
    try {
      judged = judge(applicationId, recoveryId, commandId, submittedAt);
    } catch (RefusedException unavailable) {
      ports.signals().checkPostponed();
      return;
    }
    once(delivery, () -> complete(applicationId, recoveryId, commandId, judged));
  }

  @Override
  public void changed(Delivery delivery, UUID recoveryId, String status, Instant at) {
    once(
        delivery,
        () ->
            ports
                .recoveries()
                .statusApplied(
                    recoveryId,
                    delivery.applicationId(),
                    Retention.endOfRecovery(status, at).orElse(null),
                    delivery.sequence()));
  }

  private Judged judge(UUID applicationId, UUID recoveryId, UUID commandId, Instant submittedAt) {
    var examined = examination.examine(applicationId, recoveryId, commandId);
    var chip = examined.chip();
    if (chip == null) {
      return new Judged(Verdict.NOT_PASS, List.of(String.valueOf(examined.problem())), null);
    }
    LocalDate submitted = LocalDate.ofInstant(submittedAt, EkycPolicy.SUBMISSION_ZONE);
    var assessed =
        RecoveryAssessment.of(
            chip, examined.accountNumber(), examined.measured(), submitted, policy);
    var measured = examined.measured();
    var scores =
        new EkycCheck.Scores(
            true, measured.chipLikeness(), measured.attack(), null, examined.models());
    var limits = policy.thresholds();
    var chipLimits = policy.recovery().chip();
    var applied =
        new EkycPolicy.Thresholds(
            chipLimits.pass(),
            chipLimits.review(),
            limits.attackReview(),
            limits.attackReject(),
            limits.textConfidence());
    var evidence =
        new EkycCheck.Evidence(
            scores,
            applied,
            !submitted.isBefore(chip.dateOfBirth().plusYears(EkycPolicy.ADULT_AGE)),
            EkycPolicy.CITIZEN.contains(chip.nationality()),
            new EkycCheck.OnboardingMatch(
                measured.onboardingLikeness(), policy.recovery().onboarding()));
    return new Judged(assessed.verdict(), assessed.reasons(), evidence);
  }

  private void complete(UUID applicationId, UUID recoveryId, UUID commandId, Judged judged) {
    int failedBefore = ports.checks().failedRecoveryCaptures(recoveryId);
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
            recoveryId);
    ports.checks().save(check);
    ports.events().recoveryChecked(check);
    ports
        .audit()
        .write(
            new AuditFact(
                SERVICE,
                "recovery-checked",
                outcome.name(),
                check.reasonCodes(),
                check.checkId().toString()),
            applicationId);
    ports.signals().recoveryChecked(outcome);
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
