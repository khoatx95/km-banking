package com.kbi.audit.application.port.in;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Notes when the period of an application's records starts (PRD-003 Record periods). */
public interface RecordLifecycleUseCase {
  /** Notes the status an application reached. */
  void statusChanged(UUID applicationId, String status, boolean decided, Instant at);

  /** Notes that the account of an application was closed. */
  void accountClosed(UUID applicationId, LocalDate closedOn);
}
