package com.kbi.document.application.port.out;

import com.kbi.document.application.model.DueRecovery;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** When the records of each recovery end. */
public interface RecoveryRecords {
  /** Sets the end of the records from a status, unless a newer status was already applied. */
  void statusApplied(UUID recoveryId, UUID applicationId, @Nullable Instant endsAt, long sequence);

  /** At most {@code limit} recoveries whose period ended, that are not held and not erased. */
  List<DueRecovery> due(Instant now, int limit);

  /**
   * Removes the files of the recovery; the database refuses when the period has not ended or a hold
   * keeps the application. Returns whether it was erased now.
   */
  boolean erase(UUID recoveryId);

  /** How many recoveries ended before the time, are not held and are still not erased. */
  int overdue(Instant endedBefore);
}
