package com.kbi.risk.application.port.in;

import com.kbi.risk.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The commands and statuses of onboarding. */
public interface CommandUseCase {
  /**
   * Decides from the results the command names, or publishes the stored decision of the command
   * again.
   */
  void decide(
      Delivery delivery,
      UUID commandId,
      @Nullable UUID ekycCheckId,
      @Nullable UUID screeningCheckId);

  /** Applies a status of the application. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);
}
