package com.kbi.ekyc.application.port.in;

import com.kbi.ekyc.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;

/** The check of the captures of a recovery, and what follows from its status (SAD-005). */
public interface RecoveryCheckUseCase {
  /**
   * Checks the newest captures of the recovery, or publishes the stored result of the command
   * again. {@code submittedAt} is the day against which the expiry of the card is judged.
   */
  void check(Delivery delivery, UUID recoveryId, UUID commandId, Instant submittedAt);

  /** Applies a status of the recovery, from which the end of its records follows. */
  void changed(Delivery delivery, UUID recoveryId, String status, Instant at);
}
