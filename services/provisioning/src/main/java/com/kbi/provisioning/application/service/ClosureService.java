package com.kbi.provisioning.application.service;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.application.port.in.ClosureUseCase;
import com.kbi.provisioning.application.port.out.CoreBank;
import com.kbi.provisioning.application.port.out.RetentionRepository;
import com.kbi.provisioning.domain.AuditFact;
import com.kbi.provisioning.domain.BankRecords;
import com.kbi.provisioning.domain.Command;
import com.kbi.provisioning.domain.ProvisioningRequest;
import com.kbi.provisioning.domain.RefusedException;
import com.kbi.provisioning.domain.RequestState;
import com.kbi.provisioning.domain.Retention;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Closes the records of an abandoned application (SAD-001 Compensation). It has no limit of tries:
 * onboarding sends the command again until it gets an answer.
 */
public class ClosureService implements ClosureUseCase {
  private static final String SERVICE = "provisioning";
  private static final ZoneId BANK_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  private final Stores stores;
  private final CoreBank bank;
  private final RetentionRepository retention;
  private final Clock clock;

  /** Creates the service from its collaborators. */
  public ClosureService(Stores stores, CoreBank bank, RetentionRepository retention, Clock clock) {
    this.stores = stores;
    this.bank = bank;
    this.retention = retention;
    this.clock = clock;
  }

  @Override
  public void close(Delivery delivery, UUID commandId) {
    Optional<ProvisioningRequest> claim =
        stores.unitOfWork().execute(() -> claim(delivery, commandId));
    if (claim.isEmpty()) {
      return;
    }
    var held = claim.orElseThrow();
    BankRecords found = held.records();
    try {
      found = bank.lookUp(Opening.call(held, "closure-lookup")).or(found);
      if (found.any()) {
        bank.close(Opening.call(held, "closure"), found);
      }
    } catch (RefusedException refused) {
      var records = found;
      stores.unitOfWork().execute(() -> release(held, records, Opening.code(refused)));
      return;
    }
    var records = found;
    stores.unitOfWork().execute(() -> closed(held, records));
    stores.signals().closed();
  }

  private Optional<ProvisioningRequest> claim(Delivery delivery, UUID commandId) {
    if (!stores.inbox().firstTime(delivery.eventId())) {
      return Optional.empty();
    }
    var now = clock.instant();
    var command = Command.of(commandId);
    ProvisioningRequest request =
        stores
            .requests()
            .lock(delivery.applicationId())
            .map(known -> known.received(command))
            .orElseGet(() -> ProvisioningRequest.open(delivery.applicationId(), command));
    if (request.state() == RequestState.CLOSED) {
      var answered = request.announced();
      stores.requests().save(answered);
      stores.events().accountClosed(answered, LocalDate.ofInstant(now, BANK_ZONE));
      return Optional.empty();
    }
    var closing = request.in(RequestState.CLOSING);
    if (closing.waiting(now)) {
      // From now on nothing is created; the command comes again.
      stores.requests().save(closing);
      return Optional.empty();
    }
    var held = closing.held(now);
    stores.requests().save(held);
    stores.requests().started(held, now);
    return Optional.of(held);
  }

  private boolean release(ProvisioningRequest held, BankRecords found, String why) {
    var now = clock.instant();
    var current = stores.requests().lock(held.applicationId()).orElseThrow();
    stores.requests().finished(held, why, now);
    stores.requests().save(current.released(found, false, now));
    audit(held, "FAILED", why);
    return true;
  }

  private boolean closed(ProvisioningRequest held, BankRecords found) {
    var now = clock.instant();
    LocalDate today = LocalDate.ofInstant(now, BANK_ZONE);
    var next =
        stores
            .requests()
            .lock(held.applicationId())
            .orElseThrow()
            .released(found, false, now)
            .in(RequestState.CLOSED)
            .announced();
    stores.requests().finished(held, "records-closed", now);
    stores.requests().save(next);
    stores.events().accountClosed(next, today);
    retention.closed(held.applicationId(), Retention.endAfterClosing(today));
    audit(held, "COMPLETED", found.any() ? "records-closed" : "nothing-to-close");
    return true;
  }

  private void audit(ProvisioningRequest held, String outcome, String why) {
    stores
        .audit()
        .write(
            new AuditFact(
                SERVICE,
                "account-closure-tried",
                outcome,
                List.of(why),
                held.command().commandId().toString()),
            held.applicationId());
  }
}
