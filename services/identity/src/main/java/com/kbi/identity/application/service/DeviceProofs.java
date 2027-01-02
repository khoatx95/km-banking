package com.kbi.identity.application.service;

import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.StepTokens;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.domain.Challenge;
import com.kbi.identity.domain.ChallengePurpose;
import com.kbi.identity.domain.DeviceBinding;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Instant;
import java.util.UUID;

/** Makes challenges and turns a proven one into a step token. */
public class DeviceProofs {
  private final DeviceSignatures signatures;
  private final StepTokens tokens;
  private final OneTimeSecrets secrets;
  private final Subjects subjects;
  private final Signals signals;
  private final RecoveryCredentials replaced;

  /** Creates the proofs from their collaborators. */
  public DeviceProofs(
      DeviceSignatures signatures,
      StepTokens tokens,
      OneTimeSecrets secrets,
      Subjects subjects,
      Signals signals,
      RecoveryCredentials replaced) {
    this.signatures = signatures;
    this.tokens = tokens;
    this.secrets = secrets;
    this.subjects = subjects;
    this.signals = signals;
    this.replaced = replaced;
  }

  /** Refuses a text that is no key, a replaced key, and a customer who does not exist. */
  void requireUsable(String deviceKey, UUID subjectId) {
    if (!signatures.isKey(deviceKey)
        || replaced.revoked(deviceKey)
        || subjects.phoneNumber(subjectId).isEmpty()) {
      throw new RefusedException(Refusal.DEVICE_CONFLICT);
    }
  }

  Challenge newChallenge(UUID applicationId, ChallengePurpose purpose, Instant now) {
    return new Challenge(
        UUID.randomUUID(),
        applicationId,
        purpose,
        secrets.challenge(),
        now.plus(Challenge.LIFETIME));
  }

  StepToken token(DeviceBinding binding, String challenge, String signature, Instant now) {
    if (!signatures.verify(binding.deviceKey(), challenge, signature)) {
      signals.proofRefused();
      throw new RefusedException(Refusal.SIGNATURE_WRONG);
    }
    signals.stepTokenIssued();
    return tokens.issue(binding.applicationId(), binding.subjectId(), now);
  }
}
