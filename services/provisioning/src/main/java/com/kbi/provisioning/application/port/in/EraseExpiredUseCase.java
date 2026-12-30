package com.kbi.provisioning.application.port.in;

/** Erasing the applications whose record period has ended (PRD-003 FR-022, FR-023). */
public interface EraseExpiredUseCase {
  /** Erases what has ended and is not held; returns how many applications. */
  int eraseExpired();
}
