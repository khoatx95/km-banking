package com.kbi.identity.application.service;

import com.kbi.identity.application.model.NewCredential;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.RecoveryChecks;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryRules;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.RecoveryWork;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The only code that puts new credentials in force (PRD-005 FR-020, SAD-005 Replacement). All of it
 * is one transaction of the caller, with the customer locked: a process that stops before the
 * commit leaves the earlier credentials and a due timer.
 */
public class ReplacementService {
  private static final String SERVICE = "identity";

  private final Ports ports;
  private final RecoveryChanges changes;

  /** What the replacement reads and writes. */
  public record Ports(
      Credentials credentials,
      Suspensions suspensions,
      RecoveryChecks checks,
      RecoveryTimers timers,
      RecoveryEvents events) {}

  /** The credentials in force and the new one. */
  public record Credentials(Devices devices, Passkeys passkeys, RecoveryCredentials recoveries) {}

  /** Creates it from its collaborators. */
  public ReplacementService(Ports ports, RecoveryChanges changes) {
    this.ports = ports;
    this.changes = changes;
  }

  /** Applies the rules once more: whatever came first since the timer was set wins. */
  void run(Recovery recovery, Instant now) {
    Optional<RecoveryEvent> event =
        recovery.status() == RecoveryStatus.WAITING
            ? Optional.of(RecoveryEvent.WAIT_ENDED)
            : RecoveryRules.decide(
                recovery, ports.checks().results(recovery.id()), changes.confirmed(recovery));
    ports.timers().cancel(recovery.id(), RecoveryWork.TimerKind.REPLACEMENT);
    if (event.isEmpty()) {
      return;
    }
    if (!event.get().replaces()) {
      changes.apply(recovery, event.get(), SERVICE, now);
      return;
    }
    swap(recovery, now);
    Recovery completed = changes.apply(recovery, event.get(), SERVICE, now);
    String reason = reason(event.get());
    ports.events().credentialsReplaced(completed, reason, now);
    changes.audit(completed, SERVICE, "credentials-replaced", "COMPLETED", List.of(reason));
  }

  private void swap(Recovery recovery, Instant now) {
    var store = ports.credentials();
    UUID applicationId = recovery.applicationId();
    NewCredential fresh =
        store
            .recoveries()
            .find(recovery.id())
            .orElseThrow(() -> new IllegalStateException("a recovery without a new device key"));
    var passkey = Objects.requireNonNull(fresh.passkey(), "new passkey");
    store
        .devices()
        .binding(applicationId)
        .ifPresent(old -> store.recoveries().revoke(old.deviceKey(), recovery, now));
    store
        .passkeys()
        .active(applicationId)
        .ifPresent(old -> store.recoveries().revoke(old.credentialId(), recovery, now));
    store.recoveries().replace(applicationId, fresh.deviceKey(), passkey);
    ports.suspensions().endAll(applicationId, now);
    store.recoveries().forget(recovery.id());
  }

  private static String reason(RecoveryEvent event) {
    if (event == RecoveryEvent.WAIT_ENDED) {
      return "WAIT_ENDED";
    }
    return event == RecoveryEvent.CHECKS_PASSED_WITH_EARLIER_CREDENTIAL
        ? "EARLIER_CREDENTIAL"
        : "REVIEW_DECIDED";
  }
}
