package com.kbi.review.application.port.out;

import com.kbi.review.application.model.DueRecovery;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The last status of each recovery and when its records end. */
public interface RecoveryRecords {
  /** Applies a status, unless a newer one was already applied. */
  void statusApplied(
      UUID recoveryId, UUID applicationId, boolean ended, @Nullable Instant endsAt, long sequence);

  /** Whether the last status of the recovery says that it takes no decision any more. */
  boolean ended(UUID recoveryId);

  /** At most {@code limit} recoveries whose period ended, that are not held and not erased. */
  List<DueRecovery> due(Instant now, int limit);

  /**
   * Removes the cases of the recovery; the database refuses when the period has not ended or a hold
   * keeps the application. Returns whether it was erased now.
   */
  boolean erase(UUID recoveryId);

  /** How many recoveries ended before the time, are not held and are still not erased. */
  int overdue(Instant endedBefore);
}
