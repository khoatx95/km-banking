package com.kbi.identity.application.service;

import com.kbi.identity.application.model.RecoveryView;
import com.kbi.identity.application.port.in.RecoveryStartUseCase;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryWork;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import com.kbi.identity.domain.Verification;
import com.kbi.identity.domain.VerificationPurpose;
import com.kbi.identity.domain.WarningSign;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Starts a recovery for the holder of the registered number (PRD-005 FR-005 to FR-008). */
public class RecoveryStartService implements RecoveryStartUseCase {
  private static final String CUSTOMER = "customer";

  private final Ports ports;
  private final Flags flags;
  private final RecoveryChanges changes;
  private final Clock clock;

  /** What a start reads and writes. */
  public record Ports(
      UnitOfWork unitOfWork,
      Proven proven,
      Recoveries recoveries,
      RecoveryCredentials credentials,
      RecoveryTimers timers,
      DeviceSignatures signatures,
      KeyedSteps keyed,
      Outputs outputs) {}

  /** The verified number and its accounts. */
  public record Proven(Verifications verifications, Subjects subjects, Suspensions accounts) {}

  /** Who is told. */
  public record Outputs(RecoveryEvents events, AuditTrail audit, RecoverySignals signals) {}

  /** The feature flag and the setting for the first weeks after a launch. */
  public record Flags(boolean enabled, boolean reviewEveryCase) {}

  /** Creates it from its collaborators. */
  public RecoveryStartService(Ports ports, Flags flags, RecoveryChanges changes, Clock clock) {
    this.ports = ports;
    this.flags = flags;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  public RecoveryView start(UUID verificationId, String requestKey, String deviceKey) {
    if (!flags.enabled()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return ports.unitOfWork().execute(() -> once(verificationId, requestKey, deviceKey));
  }

  private RecoveryView once(UUID verificationId, String requestKey, String deviceKey) {
    Verification verification =
        ports
            .proven()
            .verifications()
            .lock(verificationId)
            .filter(found -> found.purpose() == VerificationPurpose.RECOVERY)
            .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
    String request = "start:" + deviceKey;
    var earlier = ports.keyed().earlier(verificationId, requestKey, request);
    if (earlier.isPresent()) {
      return RecoveryViews.read(earlier.get());
    }
    Instant now = clock.instant();
    verification.requireProven(now);
    if (ports.recoveries().startedBy(verificationId)) {
      // A confirmation of a number starts at most one recovery (FR-005).
      throw new RefusedException(Refusal.NOT_VERIFIED);
    }
    Recovery.Account account = account(verification.subjectId());
    if (!ports.signatures().isKey(deviceKey) || ports.credentials().taken(deviceKey)) {
      throw new RefusedException(Refusal.DEVICE_CONFLICT);
    }
    RecoveryView view =
        resumed(account, deviceKey).orElseGet(() -> begin(account, verificationId, deviceKey, now));
    ports.keyed().keep(verificationId, requestKey, request, RecoveryViews.kept(view));
    return view;
  }

  private Recovery.Account account(@Nullable UUID subjectId) {
    if (subjectId == null) {
      throw new RefusedException(Refusal.NO_ACCOUNT);
    }
    ports.proven().subjects().lock(subjectId);
    List<UUID> accounts = ports.proven().accounts().openAccounts(subjectId);
    if (accounts.size() > 1) {
      ports.outputs().signals().twoAccounts();
    }
    if (accounts.size() != 1) {
      throw new RefusedException(Refusal.NO_ACCOUNT);
    }
    return new Recovery.Account(subjectId, accounts.getFirst());
  }

  /** The open recovery, when the same device asks again. */
  private Optional<RecoveryView> resumed(Recovery.Account account, String deviceKey) {
    return ports
        .recoveries()
        .openOf(account.subjectId())
        .flatMap(open ->
            ports
                .credentials()
                .find(open.id())
                .filter(credential -> credential.deviceKey().equals(deviceKey))
                .map(credential -> RecoveryViews.of(open, credential.passkey() != null)));
  }

  private RecoveryView begin(
      Recovery.Account account, UUID verificationId, String deviceKey, Instant now) {
    Set<WarningSign> signs = EnumSet.noneOf(WarningSign.class);
    ports
        .recoveries()
        .openOf(account.subjectId())
        .ifPresent(open -> {
          changes.apply(open, RecoveryEvent.CUSTOMER_CANCELLED, CUSTOMER, now);
          signs.add(WarningSign.OTHER_DEVICE);
        });
    Instant since = now.minus(RecoveryWork.REPEAT_WINDOW);
    if (ports.recoveries().unfinishedSince(account.subjectId(), since) >= RecoveryWork.REPEATS) {
      signs.add(WarningSign.REPEATED);
    }
    if (flags.reviewEveryCase()) {
      signs.add(WarningSign.EVERY_CASE);
    }
    Recovery recovery = Recovery.started(UUID.randomUUID(), account, signs, now);
    ports.recoveries().add(recovery, verificationId);
    ports.credentials().add(recovery.id(), deviceKey);
    ports
        .timers()
        .start(
            recovery.id(), RecoveryWork.TimerKind.START_EXPIRY, now.plus(RecoveryWork.STEP_LIMIT));
    ports.outputs().events().statusChanged(recovery);
    List<String> reasons = signs.stream().map(WarningSign::code).toList();
    ports
        .outputs()
        .audit()
        .write(
            new AuditFact(
                CUSTOMER, "recovery-started", "COMPLETED", reasons, recovery.id().toString()),
            recovery.applicationId());
    ports.outputs().signals().started();
    return RecoveryViews.of(recovery, false);
  }
}
