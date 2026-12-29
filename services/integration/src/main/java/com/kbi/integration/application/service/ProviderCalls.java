package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.out.AdapterSettings;
import com.kbi.integration.application.port.out.AuditTrail;
import com.kbi.integration.application.port.out.OperationStore;
import com.kbi.integration.application.port.out.Signals;
import com.kbi.integration.application.port.out.UnitOfWork;
import com.kbi.integration.domain.AuditFact;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.ReferenceReusedException;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.StoredOperation;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Every provider call: the flag, the reference of an operation that is not repeatable, the record
 * before the call and the outcome with its audit entry after it (PRD-002 FR-005, FR-007, FR-011).
 */
public class ProviderCalls {
  private static final Duration FLAG_OFF_WAIT = Duration.ofMinutes(1);

  private final UnitOfWork unitOfWork;
  private final OperationStore operations;
  private final AdapterSettings settings;
  private final AuditTrail audit;
  private final Signals signals;
  private final Clock clock;

  /** Creates the provider calls from their collaborators. */
  public ProviderCalls(
      UnitOfWork unitOfWork,
      OperationStore operations,
      AdapterSettings settings,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.operations = operations;
    this.settings = settings;
    this.audit = audit;
    this.signals = signals;
    this.clock = clock;
  }

  /** Performs the operation at the provider. */
  public <T> Performed<T> perform(
      Operation operation, CallerRequest request, Function<ProviderCall, Reply<T>> provider) {
    if (!settings.enabled(operation.adapter())) {
      return new Performed<>(
          UUID.randomUUID(),
          clock.instant(),
          Reply.without(Outcome.UNAVAILABLE, "feature-off", 0, FLAG_OFF_WAIT));
    }
    var started =
        new StoredOperation(
            UUID.randomUUID(),
            request.applicationId(),
            operation,
            settings.provider(operation.adapter()),
            request.caller(),
            request.reference(),
            null,
            null,
            0,
            clock.instant());
    if (!unitOfWork.execute(() -> operations.start(started))) {
      return earlier(operation, request);
    }
    Reply<T> reply =
        provider.apply(
            new ProviderCall(started.id(), request.applicationId(), request.reference()));
    Duration took = Duration.between(started.startedAt(), clock.instant());
    record(started, reply, took);
    return new Performed<>(started.id(), clock.instant(), reply);
  }

  /** Records the outcome and its audit entry together, once. */
  void record(StoredOperation operation, Reply<?> reply, Duration took) {
    boolean recorded =
        unitOfWork.execute(() -> {
          if (!operations.finish(operation, reply, took)) {
            return false;
          }
          audit.write(fact(operation, reply, took), operation.applicationId());
          return true;
        });
    if (recorded) {
      signals.finished(operation.operation(), reply.outcome(), took);
    }
  }

  private <T> Performed<T> earlier(Operation operation, CallerRequest request) {
    StoredOperation stored =
        unitOfWork.execute(() ->
            operations
                .find(operation, request.caller(), request.reference())
                .orElseThrow(ReferenceReusedException::new));
    if (!stored.applicationId().equals(request.applicationId())) {
      throw new ReferenceReusedException();
    }
    // A call that still runs may have reached the provider.
    Outcome outcome = stored.outcome() == null ? Outcome.OUTCOME_UNKNOWN : stored.outcome();
    Reply<T> reply =
        new Reply<>(
            outcome,
            stored.providerReference(),
            null,
            List.of("repeated"),
            stored.attempts(),
            null);
    return new Performed<>(stored.id(), stored.startedAt(), reply);
  }

  /** The audit entry of one provider call; the entry's reference is the operation. */
  private static AuditFact fact(StoredOperation operation, Reply<?> reply, Duration took) {
    String provided = reply.providerReference();
    var codes =
        new java.util.ArrayList<>(
            List.of(
                "provider." + operation.provider(),
                "attempts." + reply.attempts(),
                "duration-ms." + took.toMillis()));
    if (provided != null) {
      codes.add(clip("ref." + provided.replaceAll("[^A-Za-z0-9_.-]", "_")));
    }
    reply.reasonCodes().stream().limit(8).forEach(code -> codes.add(clip(code)));
    return new AuditFact(
        operation.caller(),
        "provider-" + operation.operation().id(),
        reply.outcome().name(),
        codes,
        operation.id().toString());
  }

  private static String clip(String code) {
    return code.length() > 60 ? code.substring(0, 60) : code;
  }
}
