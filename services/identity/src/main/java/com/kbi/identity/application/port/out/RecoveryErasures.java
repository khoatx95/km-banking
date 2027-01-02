package com.kbi.identity.application.port.out;

import java.util.List;
import java.util.UUID;

/** Removal of expired and cancelled recoveries (PRD-005 FR-029). */
public interface RecoveryErasures {
  /** Unfinished recoveries that are old enough and not held. */
  List<UUID> due(int limit);

  /** Erases one recovery, unless it is held or not yet due. */
  boolean erase(UUID recoveryId);

  /** Recoveries that are more than a day past their period and not held. */
  long overdue();
}
