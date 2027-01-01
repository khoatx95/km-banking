package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.Delivery;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** What other services say about an application, each event applied once (PRD-003 FR-022). */
public interface LifecycleUseCase {
  /** The status of the application changed; only a newer status than the last one counts. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);

  /** The account of the application was closed. */
  void accountClosed(Delivery delivery, LocalDate closedOn);

  /** A legal hold was placed or lifted. */
  void legalHoldChanged(Delivery delivery, UUID requestId, boolean placed);
}
