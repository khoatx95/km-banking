package com.kbi.identity.application.service;

import com.kbi.identity.application.model.OldDeviceChallenge;
import com.kbi.identity.application.model.Proof;
import com.kbi.identity.application.port.in.OldDeviceUseCase;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.Objection;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryChallenge;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * An earlier credential confirms or objects (PRD-005 FR-016, FR-017). A signature names its purpose
 * and recovery, so one made for anything else is useless.
 */
public class OldDeviceService implements OldDeviceUseCase {
  private static final String CUSTOMER = "customer";
  private static final String DONE = "DONE";

  private final Ports ports;
  private final RecoveryChanges changes;
  private final ObjectionService objections;
  private final Clock clock;

  /** What is read and written. */
  public record Ports(
      UnitOfWork unitOfWork,
      EarlierProofs proofs,
      Recoveries recoveries,
      RecoveryChallenges challenges,
      Suspensions suspensions,
      KeyedSteps keyed) {}

  /** What one request asks, with the challenge that it used. */
  private record Request(
      UUID applicationId, String key, RecoveryChallenge.Purpose purpose, Proof proof) {
    private String text(UUID challengeId) {
      return purpose
          + ":"
          + challengeId
          + ":"
          + Objects.requireNonNullElse(proof.signature(), proof.assertion());
    }
  }

  private record Used(UUID recoveryId, String challenge) {}

  /** Creates it from its collaborators. */
  public OldDeviceService(
      Ports ports, RecoveryChanges changes, ObjectionService objections, Clock clock) {
    this.ports = ports;
    this.changes = changes;
    this.objections = objections;
    this.clock = clock;
  }

  @Override
  public OldDeviceChallenge challenge(UUID applicationId, RecoveryChallenge.Purpose purpose) {
    return ports
        .unitOfWork()
        .execute(() -> {
          Recovery recovery = open(applicationId);
          var challenge =
              new RecoveryChallenge(
                  UUID.randomUUID(),
                  recovery.id(),
                  purpose,
                  ports.proofs().secrets().challenge(),
                  clock.instant().plus(RecoveryChallenge.LIFETIME));
          ports.challenges().add(challenge);
          return new OldDeviceChallenge(
              recovery.id(), challenge.id(), challenge.value(), challenge.expiresAt());
        });
  }

  @Override
  public void confirm(UUID applicationId, String requestKey, UUID challengeId, Proof proof) {
    var request = new Request(applicationId, requestKey, RecoveryChallenge.Purpose.CONFIRM, proof);
    act(request, challengeId);
  }

  @Override
  public void object(UUID applicationId, String requestKey, UUID challengeId, Proof proof) {
    var request = new Request(applicationId, requestKey, RecoveryChallenge.Purpose.OBJECT, proof);
    act(request, challengeId);
  }

  private void act(Request request, UUID challengeId) {
    // Used before the proof is checked: a challenge allows one attempt.
    Optional<Used> used = ports.unitOfWork().execute(() -> use(request, challengeId));
    if (used.isEmpty()) {
      return;
    }
    ports
        .unitOfWork()
        .execute(() -> {
          Recovery recovery =
              changes
                  .lock(used.get().recoveryId())
                  .filter(found -> !found.status().terminal())
                  .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
          ports
              .proofs()
              .require(
                  request.applicationId(),
                  recovery.id(),
                  request.purpose(),
                  used.get().challenge(),
                  request.proof());
          if (request.purpose() == RecoveryChallenge.Purpose.CONFIRM) {
            requireConfirmable(recovery);
            confirmed(recovery);
          } else {
            objections.record(recovery, Objection.Source.CUSTOMER, null);
          }
          ports.keyed().keep(recovery.id(), request.key(), request.text(challengeId), DONE);
          return true;
        });
  }

  private Optional<Used> use(Request request, UUID challengeId) {
    Recovery recovery = open(request.applicationId());
    String text = request.text(challengeId);
    if (ports.keyed().earlier(recovery.id(), request.key(), text).isPresent()) {
      return Optional.empty();
    }
    if (request.purpose() == RecoveryChallenge.Purpose.CONFIRM) {
      requireConfirmable(recovery);
    }
    String value =
        ports
            .challenges()
            .use(challengeId, recovery.id(), request.purpose(), clock.instant())
            .orElseThrow(() -> new RefusedException(Refusal.CHALLENGE_SPENT));
    return Optional.of(new Used(recovery.id(), value));
  }

  /** The wait is what a confirmation avoids, and suspended credentials confirm nothing. */
  private void requireConfirmable(Recovery recovery) {
    if (recovery.status() == RecoveryStatus.WAITING) {
      throw new RefusedException(Refusal.NOT_ALLOWED_NOW);
    }
    if (ports.suspensions().suspended(recovery.applicationId())) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
  }

  private void confirmed(Recovery recovery) {
    if (changes.confirmed(recovery)) {
      return;
    }
    Recovery confirmed = recovery.confirmed(clock.instant());
    ports.recoveries().save(confirmed);
    changes.audit(confirmed, CUSTOMER, "recovery-confirmed", "COMPLETED", List.of());
  }

  /** The open recovery of the application; an unknown application looks the same. */
  private Recovery open(UUID applicationId) {
    return ports
        .proofs()
        .devices()
        .binding(applicationId)
        .flatMap(binding -> ports.recoveries().openOf(binding.subjectId()))
        .filter(recovery -> recovery.applicationId().equals(applicationId))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }
}
