package com.kbi.screening.application.port.in;

import com.kbi.screening.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;

/** The commands and statuses of onboarding. */
public interface CommandUseCase {
  /** Screens the applicant, or publishes the stored result of the command again. */
  void screen(Delivery delivery, UUID commandId);

  /** Applies a status of the application. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);
}
