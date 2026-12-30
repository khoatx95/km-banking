package com.kbi.provisioning.application.port.out;

import java.util.UUID;

/** The events already processed (PRD-003 FR-003). */
public interface Inbox {
  /** Records the event in the current transaction; false when it was processed before. */
  boolean firstTime(UUID eventId);
}
