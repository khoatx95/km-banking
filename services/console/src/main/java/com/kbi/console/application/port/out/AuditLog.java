package com.kbi.console.application.port.out;

import com.kbi.console.application.model.AuditEntry;
import com.kbi.console.application.model.AuditQuery;
import com.kbi.console.application.model.Page;
import org.jspecify.annotations.Nullable;

/** The search of audit, called with the token of the person. */
public interface AuditLog {
  /** One page of the entries that match; audit records the search. */
  Page<AuditEntry> search(String token, AuditQuery query, @Nullable String cursor);
}
