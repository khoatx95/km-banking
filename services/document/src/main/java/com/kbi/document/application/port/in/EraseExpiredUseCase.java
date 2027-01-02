package com.kbi.document.application.port.in;

/**
 * Erasing the applications whose record period has ended (PRD-003 FR-022, FR-023), and the
 * recoveries that ended without completing (PRD-005 FR-029).
 */
public interface EraseExpiredUseCase {
  /** Erases what has ended and is not held; returns how many applications. */
  int eraseExpired();

  /** Measures how many recoveries are overdue for erasure by more than a day. */
  void measureOverdue();
}
