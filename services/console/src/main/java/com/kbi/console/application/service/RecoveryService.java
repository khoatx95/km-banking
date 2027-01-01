package com.kbi.console.application.service;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.Stopped;
import com.kbi.console.application.port.in.RecoveryUseCase;
import com.kbi.console.application.port.out.Recoveries;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Recovery steps, each with a token of the person that reaches onboarding only. */
public class RecoveryService implements RecoveryUseCase {
  private static final String AUDIENCE = "onboarding";

  private final SessionService sessions;
  private final Recoveries recoveries;

  /** Creates the service. */
  public RecoveryService(SessionService sessions, Recoveries recoveries) {
    this.sessions = sessions;
    this.recoveries = recoveries;
  }

  @Override
  public Page<Stopped> stopped(String sessionId, @Nullable String cursor) {
    return recoveries.stopped(token(sessionId), cursor);
  }

  @Override
  public void retry(String sessionId, UUID applicationId) {
    recoveries.retry(token(sessionId), applicationId);
  }

  @Override
  public void abandon(String sessionId, UUID applicationId) {
    recoveries.abandon(token(sessionId), applicationId);
  }

  private String token(String sessionId) {
    return sessions.tokenFor(sessionId, AUDIENCE);
  }
}
