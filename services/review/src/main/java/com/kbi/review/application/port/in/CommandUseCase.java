package com.kbi.review.application.port.in;

import com.kbi.review.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The commands and statuses of onboarding. */
public interface CommandUseCase {
  /**
   * Opens a case for the application; a command that has a decided case publishes its outcome
   * again.
   */
  void openCase(Delivery delivery, UUID commandId, @Nullable UUID decisionId);

  /** Applies a status of the application. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);
}
