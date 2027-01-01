package com.kbi.notification.application.port.in;

import com.kbi.notification.application.model.Delivery;
import java.time.Instant;

/** The status of an application changed (PRD-001 FR-038). */
public interface StatusUseCase {
  /** Plans the message of the change and keeps the record period. */
  void changed(Delivery delivery, String status, boolean decided, Instant at);
}
