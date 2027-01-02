package com.kbi.identity.application.service;

import com.kbi.identity.application.port.in.RecoveryPasskeyUseCase;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryChallenge;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The new passkey of a recovery, which stays apart from the one in force (PRD-005 FR-009). */
public class RecoveryPasskeyService implements RecoveryPasskeyUseCase {
  private static final String CUSTOMER = "customer";
  private static final String DONE = "DONE";

  private final Ports ports;
  private final RecoveryChanges changes;
  private final Clock clock;

  /** What the registration reads and writes. */
  public record Ports(
      UnitOfWork unitOfWork,
      RecoveryCredentials credentials,
      KeyedSteps keyed,
      Registration registration) {}

  /** The registration of the new passkey. */
  public record Registration(
      RecoveryChallenges challenges,
      PasskeyCeremony ceremony,
      OneTimeSecrets secrets,
      Signals signals) {}

  /** Creates it from its collaborators. */
  public RecoveryPasskeyService(Ports ports, RecoveryChanges changes, Clock clock) {
    this.ports = ports;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  public String passkeyOptions(UUID recoveryId) {
    return ports
        .unitOfWork()
        .execute(() -> {
          started(recoveryId);
          var challenge =
              new RecoveryChallenge(
                  UUID.randomUUID(),
                  recoveryId,
                  RecoveryChallenge.Purpose.PASSKEY,
                  ports.registration().secrets().challenge(),
                  clock.instant().plus(RecoveryChallenge.LIFETIME));
          ports.registration().challenges().add(challenge);
          // A random user handle: an authenticator never replaces the earlier passkey with the new
          // one.
          return ports.registration().ceremony().options(UUID.randomUUID(), challenge.value());
        });
  }

  @Override
  public void registerPasskey(UUID recoveryId, String requestKey, String credential) {
    String request = "passkey:" + credential;
    // The challenge is used up before the answer is checked: it allows one attempt.
    Optional<String> value =
        ports
            .unitOfWork()
            .execute(() -> {
              Recovery recovery = lock(recoveryId);
              if (ports.keyed().earlier(recoveryId, requestKey, request).isPresent()) {
                return Optional.of(DONE);
              }
              requireStarted(recovery);
              return Optional.of(
                  ports
                      .registration()
                      .challenges()
                      .useLatest(recoveryId, RecoveryChallenge.Purpose.PASSKEY, clock.instant())
                      .orElseThrow(() -> new RefusedException(Refusal.PASSKEY_REFUSED)));
            });
    if (value.filter(DONE::equals).isPresent()) {
      return;
    }
    var passkey =
        ports
            .registration()
            .ceremony()
            .verify(credential, value.orElseThrow())
            .orElseThrow(() -> {
              ports.registration().signals().proofRefused();
              return new RefusedException(Refusal.PASSKEY_REFUSED);
            });
    ports
        .unitOfWork()
        .execute(() -> {
          final Recovery recovery = started(recoveryId);
          // Neither a passkey in force nor a replaced one can be registered again (FR-020).
          if (ports.credentials().taken(passkey.credentialId())) {
            throw new RefusedException(Refusal.PASSKEY_REFUSED);
          }
          ports.credentials().storePasskey(recoveryId, passkey);
          ports.keyed().keep(recoveryId, requestKey, request, DONE);
          changes.audit(recovery, CUSTOMER, "recovery-passkey-registered", "COMPLETED", List.of());
          return true;
        });
  }

  /** The locked recovery, which still waits for its evidence. */
  private Recovery started(UUID recoveryId) {
    Recovery recovery = lock(recoveryId);
    requireStarted(recovery);
    return recovery;
  }

  private Recovery lock(UUID recoveryId) {
    return changes.lock(recoveryId).orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  private static void requireStarted(Recovery recovery) {
    if (recovery.status() != RecoveryStatus.STARTED) {
      throw new RefusedException(Refusal.NOT_ALLOWED_NOW);
    }
  }
}
