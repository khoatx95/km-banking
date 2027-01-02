package com.kbi.identity.application.service;

import com.kbi.identity.application.model.Proof;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.domain.RecoveryChallenge;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.UUID;

/** Checks that a request carries the proof of a credential that is in force (PRD-005 FR-017). */
public class EarlierProofs {
  private final Credentials credentials;

  /** The credentials in force and how their proofs are checked. */
  public record Credentials(
      Devices devices,
      Passkeys passkeys,
      DeviceSignatures signatures,
      PasskeyCeremony ceremony,
      OneTimeSecrets secrets,
      Signals signals) {}

  /** Creates it from its collaborators. */
  public EarlierProofs(Credentials credentials) {
    this.credentials = credentials;
  }

  Devices devices() {
    return credentials.devices();
  }

  OneTimeSecrets secrets() {
    return credentials.secrets();
  }

  /** Refuses a proof that the device key or the passkey did not make over the challenge. */
  void require(
      UUID applicationId,
      UUID recoveryId,
      RecoveryChallenge.Purpose purpose,
      String challenge,
      Proof proof) {
    String signature = proof.signature();
    if (signature == null) {
      assertion(applicationId, challenge, Objects.requireNonNull(proof.assertion(), "assertion"));
    } else {
      String text = RecoveryChallenge.signed(purpose, recoveryId, challenge);
      signature(applicationId, text, signature);
    }
  }

  private void signature(UUID applicationId, String text, String signature) {
    var binding =
        credentials
            .devices()
            .binding(applicationId)
            .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
    if (!credentials.signatures().verifyText(binding.deviceKey(), text, signature)) {
      credentials.signals().proofRefused();
      throw new RefusedException(Refusal.SIGNATURE_WRONG);
    }
  }

  private void assertion(UUID applicationId, String challenge, String assertion) {
    var passkey = credentials.passkeys().active(applicationId);
    OptionalLong counter =
        passkey
            .map(active -> credentials.ceremony().authenticated(active, assertion, challenge))
            .orElseGet(OptionalLong::empty);
    boolean accepted =
        counter.isPresent()
            && passkey.orElseThrow().acceptsCounter(counter.getAsLong())
            && credentials
                .passkeys()
                .counted(applicationId, passkey.orElseThrow(), counter.getAsLong());
    if (!accepted) {
      credentials.signals().proofRefused();
      throw new RefusedException(Refusal.PASSKEY_REFUSED);
    }
  }
}
