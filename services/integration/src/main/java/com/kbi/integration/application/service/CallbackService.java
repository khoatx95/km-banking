package com.kbi.integration.application.service;

import com.kbi.integration.application.port.in.CallbackUseCase;
import com.kbi.integration.application.port.out.AdapterSettings;
import com.kbi.integration.application.port.out.AuditTrail;
import com.kbi.integration.application.port.out.CallbackSignatures;
import com.kbi.integration.application.port.out.CallbackStore;
import com.kbi.integration.application.port.out.OperationStore;
import com.kbi.integration.application.port.out.ResultEvents;
import com.kbi.integration.application.port.out.Signals;
import com.kbi.integration.application.port.out.UnitOfWork;
import com.kbi.integration.domain.Adapter;
import com.kbi.integration.domain.AuditFact;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.StoredOperation;
import com.kbi.integration.domain.UnknownSigningException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Stores a callback and publishes its result in one transaction, before the provider gets the
 * confirmation (PRD-002 FR-019, FR-020).
 */
public class CallbackService implements CallbackUseCase {
  private static final Duration OLDEST = Duration.ofMinutes(5);

  private final UnitOfWork unitOfWork;
  private final OperationStore operations;
  private final CallbackStore callbacks;
  private final ResultEvents events;
  private final AuditTrail audit;
  private final CallbackSignatures signatures;
  private final AdapterSettings settings;
  private final Signals signals;
  private final Clock clock;

  /** Creates the callback service from its collaborators. */
  public CallbackService(
      UnitOfWork unitOfWork,
      OperationStore operations,
      CallbackStore callbacks,
      ResultEvents events,
      AuditTrail audit,
      CallbackSignatures signatures,
      AdapterSettings settings,
      Signals signals,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.operations = operations;
    this.callbacks = callbacks;
    this.events = events;
    this.audit = audit;
    this.signatures = signatures;
    this.settings = settings;
    this.signals = signals;
    this.clock = clock;
  }

  @Override
  public boolean authentic(String timestamp, byte[] body, String signature) {
    if (!timestamp.matches("[0-9]{1,12}")) {
      return false;
    }
    Duration age =
        Duration.between(Instant.ofEpochSecond(Long.parseLong(timestamp)), clock.instant());
    if (age.abs().compareTo(OLDEST) > 0) {
      return false;
    }
    byte[] prefix = (timestamp + ".").getBytes(StandardCharsets.US_ASCII);
    byte[] signed = Arrays.copyOf(prefix, prefix.length + body.length);
    System.arraycopy(body, 0, signed, prefix.length, body.length);
    return signatures.matches(signed, signature);
  }

  @Override
  public void refused(String reason) {
    signals.callbackRejected(reason);
  }

  @Override
  public void signingCompleted(String callbackId, String signingReference, boolean signed) {
    String provider = settings.provider(Adapter.E_SIGNATURE);
    Outcome outcome = signed ? Outcome.SUCCEEDED : Outcome.DECLINED;
    unitOfWork.execute(() -> {
      // Only the provider that started the signing may end it.
      StoredOperation signing =
          operations
              .findByProviderReference(Operation.START_SIGNING, provider, signingReference)
              .orElseThrow(UnknownSigningException::new);
      if (!callbacks.add(provider, callbackId, signing.id(), outcome)) {
        return false;
      }
      events.completed(signing, outcome);
      audit.write(
          new AuditFact(
              "integration",
              "signing-completed",
              outcome.name(),
              List.of("provider." + provider),
              signing.id().toString()),
          signing.applicationId());
      return true;
    });
  }
}
