package com.kbi.audit.application.service;

import com.kbi.audit.application.port.out.CurrentTrace;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.Chain;
import com.kbi.audit.domain.Origin;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Appends the audit service's own actions to the chain, inside the caller's transaction. */
public class Journal {
  private final LedgerRepository ledger;
  private final CurrentTrace trace;
  private final Clock clock;

  /** Creates the journal from its collaborators. */
  public Journal(LedgerRepository ledger, CurrentTrace trace, Clock clock) {
    this.ledger = ledger;
    this.trace = trace;
    this.clock = clock;
  }

  void write(AuditFact fact, @Nullable UUID applicationId) {
    long sequence = ledger.nextOwnSequence();
    Instant now = clock.instant();
    AuditEvent event =
        new AuditEvent(
            UUID.randomUUID(), new Origin("audit", sequence), now, applicationId, trace.id(), fact);
    ledger.append(Chain.extend(ledger.lockHead(), List.of(event), now));
  }
}
