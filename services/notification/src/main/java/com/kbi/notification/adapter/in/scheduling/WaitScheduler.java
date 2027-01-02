package com.kbi.notification.adapter.in.scheduling;

import com.kbi.notification.application.port.in.RecoveryUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tells a wait again that no channel accepted (PRD-005 FR-025). */
@Component
public class WaitScheduler {
  private final RecoveryUseCase recoveries;

  /** Creates the scheduler. */
  public WaitScheduler(RecoveryUseCase recoveries) {
    this.recoveries = recoveries;
  }

  @Scheduled(fixedDelayString = "${notification.jobs.wait-interval:1m}")
  void repeatUnreached() {
    recoveries.repeatUnreached();
  }
}
