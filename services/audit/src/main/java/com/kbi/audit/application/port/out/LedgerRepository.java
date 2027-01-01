package com.kbi.audit.application.port.out;

import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.ChainedEntry;
import java.util.List;

/** The end of the stored log, which can only grow (FR-017). */
public interface LedgerRepository {
  /** Records the IDs of the events and returns those not seen before. */
  List<AuditEvent> claim(List<AuditEvent> events);

  /** The head, locked until the transaction ends. */
  ChainHead lockHead();

  /** Appends entries after the locked head. */
  void append(List<ChainedEntry> entries);

  /** The next audit number of this service itself. */
  long nextOwnSequence();

  /** The last entry of the chain, without a lock. */
  ChainHead head();
}
