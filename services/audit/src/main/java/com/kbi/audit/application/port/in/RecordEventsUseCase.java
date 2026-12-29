package com.kbi.audit.application.port.in;

import com.kbi.audit.domain.AuditEvent;
import java.util.List;

/** Appends audit events to the chain, each exactly once (FR-003, FR-018). */
public interface RecordEventsUseCase {
  /** Appends the events that were not recorded before. */
  void record(List<AuditEvent> events);
}
