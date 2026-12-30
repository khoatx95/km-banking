package com.kbi.provisioning.application.port.in;

import com.kbi.provisioning.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;

/** The end of the applications and their legal holds (PRD-003 FR-022). */
public interface LifecycleUseCase {
  /** Applies a status of the application. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);

  /** Places or lifts a legal hold, confirmed by two people. */
  void legalHoldChanged(Delivery delivery, UUID requestId, boolean placed);
}
