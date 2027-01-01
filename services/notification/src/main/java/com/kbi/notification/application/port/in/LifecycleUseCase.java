package com.kbi.notification.application.port.in;

import com.kbi.notification.application.model.Delivery;
import java.time.LocalDate;
import java.util.UUID;

/** The closing of accounts and legal holds, from which erasure follows (PRD-003 FR-022). */
public interface LifecycleUseCase {
  /** The account was closed, from which the record period follows. */
  void accountClosed(Delivery delivery, LocalDate closedOn);

  /** A legal hold was placed or lifted. */
  void legalHoldChanged(Delivery delivery, UUID requestId, boolean placed);
}
