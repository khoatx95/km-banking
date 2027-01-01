package com.kbi.console.application.service;

import com.kbi.console.application.model.AuditEntry;
import com.kbi.console.application.model.AuditQuery;
import com.kbi.console.application.model.Page;
import com.kbi.console.application.port.in.AuditUseCase;
import com.kbi.console.application.port.out.AuditLog;
import org.jspecify.annotations.Nullable;

/** The search, with a token of the person that reaches audit only. */
public class AuditService implements AuditUseCase {
  private final SessionService sessions;
  private final AuditLog log;

  /** Creates the service. */
  public AuditService(SessionService sessions, AuditLog log) {
    this.sessions = sessions;
    this.log = log;
  }

  @Override
  public Page<AuditEntry> search(String sessionId, AuditQuery query, @Nullable String cursor) {
    return log.search(sessions.tokenFor(sessionId, "audit"), query, cursor);
  }
}
