package com.kbi.console.application.port.in;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.Stopped;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Stopped applications in a session (PRD-004 FR-018). */
public interface RecoveryUseCase {
  /** The applications that wait for an operator. */
  Page<Stopped> stopped(String sessionId, @Nullable String cursor);

  /** Tries the provisioning again. */
  void retry(String sessionId, UUID applicationId);

  /** Gives the application up. */
  void abandon(String sessionId, UUID applicationId);
}
