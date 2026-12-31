package com.kbi.console.application.port.in;

import com.kbi.console.application.model.AuditEntry;
import com.kbi.console.application.model.AuditQuery;
import com.kbi.console.application.model.Page;
import org.jspecify.annotations.Nullable;

/** The audit search in a session (PRD-004 FR-020). */
public interface AuditUseCase {
  /** One page of the entries that match. */
  Page<AuditEntry> search(String sessionId, AuditQuery query, @Nullable String cursor);
}
