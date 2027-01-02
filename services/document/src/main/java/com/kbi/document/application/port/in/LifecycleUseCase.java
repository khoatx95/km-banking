package com.kbi.document.application.port.in;

import com.kbi.document.application.model.Delivery;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The closing of accounts and legal holds, from which erasure follows (PRD-003 FR-022). */
public interface LifecycleUseCase {
  /** The account was closed, from which the record period follows. */
  void accountClosed(Delivery delivery, LocalDate closedOn);

  /** A legal hold was placed or lifted. */
  void legalHoldChanged(Delivery delivery, UUID requestId, boolean placed);

  /** A status of the application, from which the end of its record period follows. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);

  /** The recovery of an application has a new status, from which the end of its records follows. */
  void recoveryChanged(Delivery delivery, UUID recoveryId, String status, Instant at);
}
