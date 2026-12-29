package com.kbi.onboarding.application.port.in;

/** Due timers and unanswered commands (PRD-001 FR-005, FR-006, NFR-006). */
public interface DueWorkUseCase {
  /** Applies what is due; returns for how many applications. */
  int runDue();
}
