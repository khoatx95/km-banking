package com.kbi.console.application.service;

import com.kbi.console.application.model.Hold;
import com.kbi.console.application.model.HoldRequest;
import com.kbi.console.application.model.Page;
import com.kbi.console.application.port.in.HoldUseCase;
import com.kbi.console.application.port.out.LegalHolds;
import com.kbi.console.domain.HoldStatus;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Legal holds, with a token of the person that reaches audit only. */
public class HoldService implements HoldUseCase {
  private static final String AUDIENCE = "audit";

  private final SessionService sessions;
  private final LegalHolds holds;

  /** Creates the service. */
  public HoldService(SessionService sessions, LegalHolds holds) {
    this.sessions = sessions;
    this.holds = holds;
  }

  @Override
  public Page<Hold> list(String sessionId, HoldStatus status, @Nullable String cursor) {
    return holds.list(token(sessionId), status, cursor);
  }

  @Override
  public void request(String sessionId, HoldRequest request) {
    holds.request(token(sessionId), request);
  }

  @Override
  public void confirm(String sessionId, UUID requestId) {
    holds.confirm(token(sessionId), requestId);
  }

  private String token(String sessionId) {
    return sessions.tokenFor(sessionId, AUDIENCE);
  }
}
