package com.kbi.notification.application.port.out;

import java.time.Instant;

/** Deletion of old message bookkeeping. */
public interface MessageHousekeeping {
  /** Forgets the IDs of events processed before the time. */
  void forgetProcessedBefore(Instant time);

  /** Deletes published events written before the time, unless the relay is behind. */
  void forgetPublishedBefore(Instant time);
}
