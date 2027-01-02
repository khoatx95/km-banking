package com.kbi.identity.application.service;

import com.kbi.identity.application.model.NewCredential;
import com.kbi.identity.application.model.RecoveryRecord;
import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.application.port.in.RecoveryAccessUseCase;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.StepTokens;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.DeviceBinding;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryChallenge;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The token of the new device, and what document reads (PRD-005 FR-007). */
public class RecoveryAccessService implements RecoveryAccessUseCase {
  private final UnitOfWork unitOfWork;
  private final Stores stores;
  private final Proofs proofs;
  private final Clock clock;

  /** What is read. */
  public record Stores(
      Recoveries recoveries,
      RecoveryCredentials credentials,
      RecoveryChallenges challenges,
      Devices devices) {}

  /** What proves the device and what it gets for it. */
  public record Proofs(
      DeviceSignatures signatures, StepTokens tokens, OneTimeSecrets secrets, Signals signals) {}

  /** Creates it from its collaborators. */
  public RecoveryAccessService(UnitOfWork unitOfWork, Stores stores, Proofs proofs, Clock clock) {
    this.unitOfWork = unitOfWork;
    this.stores = stores;
    this.proofs = proofs;
    this.clock = clock;
  }

  @Override
  public RecoveryChallenge challenge(UUID recoveryId) {
    return unitOfWork.execute(() -> {
      deviceKey(recoveryId);
      var challenge =
          new RecoveryChallenge(
              UUID.randomUUID(),
              recoveryId,
              RecoveryChallenge.Purpose.TOKEN,
              proofs.secrets().challenge(),
              clock.instant().plus(RecoveryChallenge.LIFETIME));
      stores.challenges().add(challenge);
      return challenge;
    });
  }

  @Override
  public StepToken token(UUID recoveryId, UUID challengeId, String signature) {
    // Used before it is checked: a challenge allows one attempt.
    var used =
        unitOfWork.execute(() -> {
          String deviceKey = deviceKey(recoveryId);
          return stores
              .challenges()
              .use(challengeId, recoveryId, RecoveryChallenge.Purpose.TOKEN, clock.instant())
              .map(value -> Map.entry(deviceKey, value));
        });
    var entry = used.orElseThrow(() -> new RefusedException(Refusal.CHALLENGE_SPENT));
    if (!proofs.signatures().verify(entry.getKey(), entry.getValue(), signature)) {
      proofs.signals().proofRefused();
      throw new RefusedException(Refusal.SIGNATURE_WRONG);
    }
    return proofs.tokens().recovery(recoveryId, clock.instant());
  }

  @Override
  public RecoveryRecord find(UUID recoveryId) {
    return unitOfWork.execute(() -> {
      Recovery recovery = require(recoveryId);
      return new RecoveryRecord(
          recovery.applicationId(), recovery.status(), recovery.consentId() != null);
    });
  }

  private Recovery require(UUID recoveryId) {
    return stores
        .recoveries()
        .find(recoveryId)
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  /** The key of the new device; after the completion it is the one in force. */
  private String deviceKey(UUID recoveryId) {
    Recovery recovery = require(recoveryId);
    Optional<String> key =
        recovery.status() == RecoveryStatus.COMPLETED
            ? stores.devices().binding(recovery.applicationId()).map(DeviceBinding::deviceKey)
            : stores.credentials().find(recoveryId).map(NewCredential::deviceKey);
    return key.orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }
}
