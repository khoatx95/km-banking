package com.kbi.ekyc.application.port.in;

import com.kbi.ekyc.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;

/** The commands and statuses of onboarding. */
public interface CommandUseCase {
  /**
   * Checks the newest captures of the applicant, or publishes the stored result of the command
   * again. {@code submittedAt} is when the applicant submitted, the day against which age and
   * expiry are judged.
   */
  void check(Delivery delivery, UUID commandId, Instant submittedAt);

  /** Applies a status of the application. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);
}
