package com.kbi.audit.application.port.out;

import java.time.Instant;

/** Old inbox and outbox rows. */
public interface MessageHousekeeping {
  /** Removes inbox rows processed before this time. */
  void forgetProcessedBefore(Instant inbox);

  /** Removes published events, only while the relay keeps up with the change log. */
  void forgetPublishedBefore(Instant outbox);
}
