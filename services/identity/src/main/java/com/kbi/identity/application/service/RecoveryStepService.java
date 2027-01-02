package com.kbi.identity.application.service;

import com.kbi.identity.application.model.RecoveryView;
import com.kbi.identity.application.port.in.RecoveryStepUseCase;
import com.kbi.identity.application.port.out.ConsentGateway;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** The steps of the new device, each done once for its key (PRD-005 FR-009, FR-010, FR-019). */
public class RecoveryStepService implements RecoveryStepUseCase {
  private static final String CUSTOMER = "customer";

  private final Ports ports;
  private final RecoveryChanges changes;
  private final Clock clock;

  /** What the steps read and write. */
  public record Ports(
      UnitOfWork unitOfWork,
      RecoveryCredentials credentials,
      KeyedSteps keyed,
      ConsentGateway consents,
      Recoveries recoveries) {}

  /** Creates it from its collaborators. */
  public RecoveryStepService(Ports ports, RecoveryChanges changes, Clock clock) {
    this.ports = ports;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  public RecoveryView consent(UUID recoveryId, String requestKey, String textVersion) {
    String request = "consent:" + textVersion;
    var before =
        ports
            .unitOfWork()
            .execute(() -> {
              Recovery recovery = lock(recoveryId);
              var earlier = ports.keyed().earlier(recoveryId, requestKey, request);
              if (earlier.isEmpty()) {
                requireStarted(recovery);
              }
              return Map.entry(recovery.applicationId(), earlier);
            });
    if (before.getValue().isPresent()) {
      return RecoveryViews.read(before.getValue().get());
    }
    // Outside a transaction: application records it, and a repeat of the step finds it there.
    UUID consent =
        ports
            .consents()
            .recoveryConsent(
                before.getKey(),
                recoveryId,
                textVersion,
                ports.keyed().downstream(recoveryId, requestKey));
    return once(
        recoveryId,
        requestKey,
        request,
        recovery -> {
          requireStarted(recovery);
          Recovery consented = recovery.consented(consent);
          ports.recoveries().save(consented);
          changes.audit(
              consented, CUSTOMER, "recovery-consent-recorded", "COMPLETED", List.of(textVersion));
          return consented;
        });
  }

  @Override
  public RecoveryView submit(UUID recoveryId, String requestKey) {
    return once(
        recoveryId,
        requestKey,
        "submission",
        recovery -> {
          requireStarted(recovery);
          if (recovery.consentId() == null || !hasPasskey(recoveryId)) {
            throw new RefusedException(Refusal.NOT_READY);
          }
          return changes.apply(
              recovery, RecoveryEvent.EVIDENCE_SUBMITTED, CUSTOMER, clock.instant());
        });
  }

  @Override
  public RecoveryView cancel(UUID recoveryId, String requestKey) {
    return once(
        recoveryId,
        requestKey,
        "cancellation",
        recovery ->
            changes.apply(recovery, RecoveryEvent.CUSTOMER_CANCELLED, CUSTOMER, clock.instant()));
  }

  @Override
  public RecoveryView status(UUID recoveryId) {
    return ports.unitOfWork().execute(() -> view(require(recoveryId)));
  }

  private RecoveryView once(
      UUID recoveryId, String requestKey, String request, UnaryOperator<Recovery> step) {
    return ports
        .unitOfWork()
        .execute(() -> {
          Recovery recovery = lock(recoveryId);
          var earlier = ports.keyed().earlier(recoveryId, requestKey, request);
          if (earlier.isPresent()) {
            return RecoveryViews.read(earlier.get());
          }
          RecoveryView view = view(step.apply(recovery));
          ports.keyed().keep(recoveryId, requestKey, request, RecoveryViews.kept(view));
          return view;
        });
  }

  private RecoveryView view(Recovery recovery) {
    return RecoveryViews.of(recovery, hasPasskey(recovery.id()));
  }

  private boolean hasPasskey(UUID recoveryId) {
    return ports
        .credentials()
        .find(recoveryId)
        .filter(credential -> credential.passkey() != null)
        .isPresent();
  }

  private Recovery lock(UUID recoveryId) {
    return changes.lock(recoveryId).orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  private Recovery require(UUID recoveryId) {
    return ports
        .recoveries()
        .find(recoveryId)
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  private static void requireStarted(Recovery recovery) {
    if (recovery.status() != RecoveryStatus.STARTED) {
      throw new RefusedException(Refusal.NOT_ALLOWED_NOW);
    }
  }
}
