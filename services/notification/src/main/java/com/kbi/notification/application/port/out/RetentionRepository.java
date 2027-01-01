package com.kbi.notification.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** When the records of each application end, and its legal hold. */
public interface RetentionRepository {
  /** Sets the end of the period from a status, unless a newer status was already applied. */
  void statusApplied(UUID applicationId, @Nullable Instant endsAt, long sequence);

  /** Sets the end of the period from the closing of the account. */
  void closed(UUID applicationId, Instant endsAt);

  /** Sets the hold, unless a newer change was already applied; returns whether it was set. */
  boolean hold(UUID applicationId, boolean placed, long sequence);

  /** At most {@code limit} applications whose period ended, that are not held and not erased. */
  List<UUID> due(Instant now, int limit);

  /**
   * Removes the customer data of the application; the database refuses when the period has not
   * ended or a hold is placed. Returns whether it was erased now.
   */
  boolean erase(UUID applicationId);
}
