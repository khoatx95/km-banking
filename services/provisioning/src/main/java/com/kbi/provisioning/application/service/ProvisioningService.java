package com.kbi.provisioning.application.service;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.application.port.in.ProvisionUseCase;
import com.kbi.provisioning.application.port.out.Proofs;
import com.kbi.provisioning.domain.AuditFact;
import com.kbi.provisioning.domain.Command;
import com.kbi.provisioning.domain.ProvisioningRequest;
import com.kbi.provisioning.domain.RequestState;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

/** One try for each delivery of a provisioning command (SAD-001 One owner for retries). */
public class ProvisioningService implements ProvisionUseCase {
  private static final String SERVICE = "provisioning";

  private final Stores stores;
  private final Proofs proofs;
  private final Opening opening;
  private final Clock clock;

  /** Creates the service from its collaborators. */
  public ProvisioningService(Stores stores, Proofs proofs, Opening opening, Clock clock) {
    this.stores = stores;
    this.proofs = proofs;
    this.opening = opening;
    this.clock = clock;
  }

  /** A held request, and why its try cannot start, if it cannot. */
  private record Claim(ProvisioningRequest request, Optional<String> missing) {}

  @Override
  public void provision(Delivery delivery, Command command) {
    Optional<Claim> claim = stores.unitOfWork().execute(() -> claim(delivery, command));
    if (claim.isEmpty()) {
      return;
    }
    // The calls run outside any transaction: the claim keeps others away meanwhile.
    var held = claim.orElseThrow();
    var tried =
        held.missing().map(Opening.Tried::failed).orElseGet(() -> opening.run(held.request()));
    stores.unitOfWork().execute(() -> record(held.request(), tried));
    stores.signals().tried(tried.outcome());
  }

  private Optional<Claim> claim(Delivery delivery, Command command) {
    if (!stores.inbox().firstTime(delivery.eventId())) {
      return Optional.empty();
    }
    ProvisioningRequest request =
        stores
            .requests()
            .lock(delivery.applicationId())
            .map(known -> known.received(command))
            .orElseGet(() -> ProvisioningRequest.open(delivery.applicationId(), command));
    var now = clock.instant();
    if (request.state() == RequestState.COMPLETED) {
      // The stored result, published again for the command that asks.
      var answered = request.announced();
      stores.requests().save(answered);
      stores.events().accountCreated(answered);
      return Optional.empty();
    }
    if (request.state() == RequestState.EXHAUSTED) {
      var answered = request.announced();
      stores.requests().save(answered);
      stores.events().attemptsExhausted(answered, "exhausted");
      return Optional.empty();
    }
    if (request.state() != RequestState.OPEN || request.waiting(now)) {
      stores.requests().save(request);
      return Optional.empty();
    }
    var held = request.held(now);
    stores.requests().save(held);
    stores.requests().started(held, now);
    return Optional.of(new Claim(held, proofs.of(held.applicationId()).missing(command, now)));
  }

  private boolean record(ProvisioningRequest held, Opening.Tried tried) {
    var now = clock.instant();
    ProvisioningRequest current = stores.requests().lock(held.applicationId()).orElseThrow();
    ProvisioningRequest next = current.released(tried.found(), tried.unanswered(), now);
    stores.requests().finished(held, tried.outcome(), now);
    // A closure that arrived meanwhile wins: the records are then closed, not announced.
    if (next.state() == RequestState.OPEN && tried.created()) {
      next = next.in(RequestState.COMPLETED).announced();
      stores.events().accountCreated(next);
    } else if (next.state() == RequestState.OPEN && next.spent()) {
      next = next.in(RequestState.EXHAUSTED).announced();
      stores.events().attemptsExhausted(next, tried.outcome());
      stores.signals().exhausted();
    }
    stores.requests().save(next);
    stores
        .audit()
        .write(
            new AuditFact(
                SERVICE,
                "account-opening-tried",
                tried.created() ? "COMPLETED" : "FAILED",
                List.of(tried.outcome(), "try." + next.progress().tries()),
                next.command().commandId().toString()),
            next.applicationId());
    return true;
  }
}
