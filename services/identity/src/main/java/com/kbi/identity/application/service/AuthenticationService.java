package com.kbi.identity.application.service;

import com.kbi.identity.application.port.in.AuthenticationUseCase;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Challenges;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.Challenge;
import com.kbi.identity.domain.ChallengePurpose;
import com.kbi.identity.domain.DeviceBinding;
import com.kbi.identity.domain.Passkey;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Accepts the active passkey together with the active device key, and issues no token. */
public class AuthenticationService implements AuthenticationUseCase {
  private final Ports ports;
  private final DeviceProofs proofs;
  private final Clock clock;

  /** What the service reads and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      DeviceStores devices,
      Challenges challenges,
      Suspensions suspensions,
      Subjects subjects,
      AuditTrail audit,
      Signals signals) {}

  /** The credentials and what checks them. */
  public record DeviceStores(
      Devices bindings, Passkeys passkeys, DeviceSignatures signatures, PasskeyCeremony ceremony) {}

  /** What was read before the signatures are checked. */
  private record Attempt(DeviceBinding binding, String challenge, @Nullable Passkey passkey) {}

  /** Creates the service from its collaborators. */
  public AuthenticationService(Ports ports, DeviceProofs proofs, Clock clock) {
    this.ports = ports;
    this.proofs = proofs;
    this.clock = clock;
  }

  @Override
  public Challenge authenticationChallenge(UUID applicationId) {
    return ports
        .unitOfWork()
        .execute(() -> {
          require(applicationId);
          Challenge challenge =
              proofs.newChallenge(applicationId, ChallengePurpose.AUTHENTICATION, clock.instant());
          ports.challenges().add(challenge);
          return challenge;
        });
  }

  @Override
  public boolean authenticate(
      UUID applicationId, UUID challengeId, String assertion, String signature) {
    Optional<Attempt> attempt = ports.unitOfWork().execute(() -> begin(applicationId, challengeId));
    OptionalLong counter =
        attempt.map(open -> check(open, assertion, signature)).orElseGet(OptionalLong::empty);
    boolean accepted = ports.unitOfWork().execute(() -> conclude(applicationId, attempt, counter));
    ports.signals().authenticationChecked(accepted);
    return accepted;
  }

  /** Uses the challenge up before anything is checked: it allows one attempt. */
  private Optional<Attempt> begin(UUID applicationId, UUID challengeId) {
    DeviceBinding binding = require(applicationId);
    return ports
        .challenges()
        .use(challengeId, applicationId, clock.instant())
        .filter(challenge -> challenge.purpose() == ChallengePurpose.AUTHENTICATION)
        .map(challenge ->
            new Attempt(
                binding,
                challenge.value(),
                ports.devices().passkeys().active(applicationId).orElse(null)));
  }

  private OptionalLong check(Attempt attempt, String assertion, String signature) {
    Passkey passkey = attempt.passkey();
    if (passkey == null
        || !ports
            .devices()
            .signatures()
            .verify(attempt.binding().deviceKey(), attempt.challenge(), signature)) {
      return OptionalLong.empty();
    }
    OptionalLong counter =
        ports.devices().ceremony().authenticated(passkey, assertion, attempt.challenge());
    return counter.isPresent() && passkey.acceptsCounter(counter.getAsLong())
        ? counter
        : OptionalLong.empty();
  }

  /** Decides under the lock of the customer, so that a suspension that was committed counts. */
  private boolean conclude(UUID applicationId, Optional<Attempt> attempt, OptionalLong counter) {
    boolean accepted = false;
    if (attempt.isPresent() && counter.isPresent()) {
      Attempt open = attempt.get();
      Passkey passkey = open.passkey();
      ports.subjects().lock(open.binding().subjectId());
      accepted =
          passkey != null
              && !ports.suspensions().suspended(applicationId)
              && ports.devices().passkeys().counted(applicationId, passkey, counter.getAsLong());
    }
    ports
        .audit()
        .write(
            new AuditFact(
                "customer",
                "authentication-checked",
                accepted ? "ACCEPTED" : "REFUSED",
                List.of(),
                null),
            applicationId);
    return accepted;
  }

  private DeviceBinding require(UUID applicationId) {
    // Suspended credentials get no challenge and no authentication (PRD-005 FR-003).
    return ports
        .devices()
        .bindings()
        .binding(applicationId)
        .filter(binding -> !binding.disabled() && !ports.suspensions().suspended(applicationId))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }
}
