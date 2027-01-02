package com.kbi.identity.application.port.in;

/** Erasing the applications whose record period has ended (PRD-003 FR-022, FR-023). */
public interface EraseExpiredUseCase {
  /** Erases what has ended and is not held; returns how many applications. */
  int eraseExpired();

  /** Counts the recoveries that are overdue for erasure, for its alert. */
  void measureOverdue();
}
