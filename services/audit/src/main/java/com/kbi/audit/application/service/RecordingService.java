package com.kbi.audit.application.service;

import com.kbi.audit.application.port.in.RecordCheckpointUseCase;
import com.kbi.audit.application.port.in.RecordEventsUseCase;
import com.kbi.audit.application.port.out.AuditSignals;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.SourceRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.Chain;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Records the events and checkpoints of the other services. */
public class RecordingService implements RecordEventsUseCase, RecordCheckpointUseCase {
  private final UnitOfWork unitOfWork;
  private final LedgerRepository ledger;
  private final SourceRepository sources;
  private final Confirmations confirmations;
  private final AuditSignals signals;
  private final Clock clock;

  /** Creates the recording service from its collaborators. */
  public RecordingService(
      UnitOfWork unitOfWork,
      LedgerRepository ledger,
      SourceRepository sources,
      Confirmations confirmations,
      AuditSignals signals,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.ledger = ledger;
    this.sources = sources;
    this.confirmations = confirmations;
    this.signals = signals;
    this.clock = clock;
  }

  @Override
  public void record(List<AuditEvent> events) {
    Instant now = clock.instant();
    List<AuditEvent> recorded =
        unitOfWork.execute(() -> {
          List<AuditEvent> fresh = ledger.claim(events);
          if (!fresh.isEmpty()) {
            ledger.append(Chain.extend(ledger.lockHead(), fresh, now));
            sources.received(fresh);
            fresh.forEach(confirmations::apply);
          }
          return fresh;
        });
    for (AuditEvent event : recorded) {
      signals.recorded(event.origin().service(), Duration.between(event.occurredAt(), now));
    }
  }

  @Override
  public void checkpoint(String service, long committed) {
    unitOfWork.execute(() -> {
      sources.checkpoint(service, committed);
      return service;
    });
  }
}
