package com.kbi.identity.application.service;

import com.kbi.identity.application.port.in.PasskeyUseCase;
import com.kbi.identity.application.port.out.Challenges;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.Challenge;
import com.kbi.identity.domain.ChallengePurpose;
import com.kbi.identity.domain.DeviceBinding;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.UUID;

/** The passkey ceremony: user verification required, stored inactive (PRD-001 FR-019). */
public class PasskeyService implements PasskeyUseCase {
  private final UnitOfWork unitOfWork;
  private final Devices devices;
  private final Challenges challenges;
  private final Passkeys passkeys;
  private final PasskeySteps steps;
  private final Clock clock;

  /** Creates the passkey service from its collaborators. */
  public PasskeyService(
      UnitOfWork unitOfWork,
      Devices devices,
      Challenges challenges,
      Passkeys passkeys,
      PasskeySteps steps,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.devices = devices;
    this.challenges = challenges;
    this.passkeys = passkeys;
    this.steps = steps;
    this.clock = clock;
  }

  @Override
  public String options(UUID applicationId) {
    return unitOfWork.execute(() -> {
      DeviceBinding binding = require(applicationId);
      Challenge challenge = steps.newChallenge(applicationId, clock.instant());
      challenges.add(challenge);
      return steps.options(binding.subjectId(), challenge.value());
    });
  }

  @Override
  public void register(UUID applicationId, String credential) {
    var challenge =
        unitOfWork.execute(() -> {
          require(applicationId);
          return challenges.useLatest(applicationId, ChallengePurpose.PASSKEY, clock.instant());
        });
    String value =
        challenge.orElseThrow(() -> new RefusedException(Refusal.PASSKEY_REFUSED)).value();
    var passkey = steps.verified(credential, value);
    boolean stored =
        unitOfWork.execute(() -> {
          if (!passkeys.store(applicationId, passkey)) {
            return false;
          }
          steps.registered(applicationId);
          return true;
        });
    if (!stored) {
      throw new RefusedException(Refusal.PASSKEY_REFUSED);
    }
  }

  private DeviceBinding require(UUID applicationId) {
    return devices
        .binding(applicationId)
        .filter(binding -> !binding.disabled())
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }
}
