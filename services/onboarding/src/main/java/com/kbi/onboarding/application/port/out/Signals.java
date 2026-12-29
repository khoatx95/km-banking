package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.domain.ApplicationStatus;
import com.kbi.onboarding.domain.Step;
import java.time.Duration;

/** Counts of what the service did (PRD-001 Rollout and Metrics). */
public interface Signals {
  /** An application was started. */
  void started();

  /** An application reached a terminal status. */
  void finished(ApplicationStatus status);

  /** A step reached its time limit in the status. */
  void timedOut(ApplicationStatus status);

  /** A command was answered after the time. */
  void answered(Step step, Duration took);

  /** An application was erased. */
  void erased();
}
