package com.kbi.identity.application.service;

import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.Challenge;
import com.kbi.identity.domain.ChallengePurpose;
import com.kbi.identity.domain.Passkey;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Instant;
import java.util.UUID;

/** The parts of the ceremony around the stored passkey. */
public class PasskeySteps {
  private final PasskeyCeremony ceremony;
  private final DeviceProofs proofs;
  private final AuditTrail audit;
  private final Signals signals;

  /** Creates the steps from their collaborators. */
  public PasskeySteps(
      PasskeyCeremony ceremony, DeviceProofs proofs, AuditTrail audit, Signals signals) {
    this.ceremony = ceremony;
    this.proofs = proofs;
    this.audit = audit;
    this.signals = signals;
  }

  Challenge newChallenge(UUID applicationId, Instant now) {
    return proofs.newChallenge(applicationId, ChallengePurpose.PASSKEY, now);
  }

  String options(UUID subjectId, String challenge) {
    return ceremony.options(subjectId, challenge);
  }

  Passkey verified(String credential, String challenge) {
    return ceremony
        .verify(credential, challenge)
        .orElseThrow(() -> {
          signals.proofRefused();
          return new RefusedException(Refusal.PASSKEY_REFUSED);
        });
  }

  void registered(UUID applicationId) {
    audit.write(AuditFact.done("identity", "passkey-registered"), applicationId);
  }
}
