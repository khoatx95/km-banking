package com.kbi.review.application.port.in;

import com.kbi.review.application.model.Delivery;
import com.kbi.review.domain.RecoveryReview;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The commands and statuses of identity about recoveries (SAD-005). */
public interface RecoveryCaseUseCase {
  /**
   * Opens a case for the recovery, which replaces an earlier one that still waits, or publishes the
   * stored decision of the command again.
   */
  void openCase(Delivery delivery, UUID commandId, RecoveryReview recovery, List<String> reasons);

  /** Applies a status of the recovery: an ended one closes its cases. */
  void changed(Delivery delivery, UUID recoveryId, String status, Instant at);
}
