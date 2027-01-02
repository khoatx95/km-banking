package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.Delivery;
import com.kbi.identity.domain.EkycOutcome;
import com.kbi.identity.domain.ReviewDecision;
import java.time.Instant;
import java.util.UUID;

/** Results that other services report about a recovery. */
public interface RecoveryResultUseCase {
  /** Takes the result of the captures. */
  void ekycChecked(
      Delivery delivery, UUID commandId, UUID recoveryId, EkycOutcome outcome, UUID checkId);

  /** Takes the decision of the two people. */
  void reviewDecided(Delivery delivery, UUID commandId, UUID recoveryId, ReviewDecision decision);

  /** A channel accepted the message about the wait, which starts the 24 hours (FR-025). */
  void waitTold(UUID recoveryId, Instant at);
}
