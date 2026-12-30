package com.kbi.notification.application.port.in;

/** Processing the dead letters again (PRD-003 FR-009). */
public interface ReplayDeadLettersUseCase {
  /** Starts a replay on behalf of the operator. */
  void replay(String operator);
}
