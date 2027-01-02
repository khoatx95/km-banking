package com.kbi.identity.application.service;

import com.kbi.identity.application.model.StepToken;
import com.kbi.identity.application.port.in.DeviceUseCase;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Challenges;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.Challenge;
import com.kbi.identity.domain.ChallengePurpose;
import com.kbi.identity.domain.DeviceBinding;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

/** Device binding and step tokens: a token follows only a signature with the bound key. */
public class DeviceService implements DeviceUseCase {
  private static final String SERVICE = "identity";

  private final UnitOfWork unitOfWork;
  private final Devices devices;
  private final Challenges challenges;
  private final DeviceProofs proofs;
  private final Suspensions suspensions;
  private final AuditTrail audit;
  private final Clock clock;

  /** Creates the device service from its collaborators. */
  public DeviceService(
      UnitOfWork unitOfWork,
      Devices devices,
      Challenges challenges,
      DeviceProofs proofs,
      Suspensions suspensions,
      AuditTrail audit,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.devices = devices;
    this.challenges = challenges;
    this.proofs = proofs;
    this.suspensions = suspensions;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public void bind(UUID applicationId, UUID subjectId, String deviceKey) {
    proofs.requireUsable(deviceKey, subjectId);
    boolean bound =
        unitOfWork.execute(() -> {
          if (devices.bind(new DeviceBinding(applicationId, subjectId, deviceKey, false))) {
            audit.write(AuditFact.done(SERVICE, "device-bound"), applicationId);
            return true;
          }
          return devices
              .binding(applicationId)
              .filter(existing -> existing.matches(subjectId, deviceKey))
              .isPresent();
        });
    if (!bound) {
      throw new RefusedException(Refusal.DEVICE_CONFLICT);
    }
  }

  @Override
  public Challenge challenge(UUID applicationId) {
    return unitOfWork.execute(() -> {
      require(applicationId);
      Challenge challenge =
          proofs.newChallenge(applicationId, ChallengePurpose.STEP_TOKEN, clock.instant());
      challenges.add(challenge);
      return challenge;
    });
  }

  @Override
  public StepToken stepToken(UUID applicationId, UUID challengeId, String signature) {
    var proven =
        unitOfWork.execute(() -> {
          DeviceBinding binding = require(applicationId);
          // Used before it is checked: a challenge allows one attempt.
          return challenges
              .use(challengeId, applicationId, clock.instant())
              .filter(challenge -> challenge.purpose() == ChallengePurpose.STEP_TOKEN)
              .map(challenge -> Map.entry(binding, challenge.value()));
        });
    var entry = proven.orElseThrow(() -> new RefusedException(Refusal.CHALLENGE_SPENT));
    return proofs.token(entry.getKey(), entry.getValue(), signature, clock.instant());
  }

  private DeviceBinding require(UUID applicationId) {
    // Suspended credentials get no challenge and no token (PRD-005 FR-003).
    return devices
        .binding(applicationId)
        .filter(binding -> !binding.disabled() && !suspensions.suspended(applicationId))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }
}
