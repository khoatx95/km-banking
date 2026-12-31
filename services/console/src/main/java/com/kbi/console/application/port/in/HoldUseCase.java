package com.kbi.console.application.port.in;

import com.kbi.console.application.model.Hold;
import com.kbi.console.application.model.HoldRequest;
import com.kbi.console.application.model.Page;
import com.kbi.console.domain.HoldStatus;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Legal holds in a session (PRD-004 FR-021, FR-022). */
public interface HoldUseCase {
  /** The requests in the state. */
  Page<Hold> list(String sessionId, HoldStatus status, @Nullable String cursor);

  /** Asks to place or to lift a hold. */
  void request(String sessionId, HoldRequest request);

  /** Confirms the request of another person. */
  void confirm(String sessionId, UUID requestId);
}
