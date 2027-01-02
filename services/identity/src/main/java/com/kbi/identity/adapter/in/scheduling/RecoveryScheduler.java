package com.kbi.identity.adapter.in.scheduling;

import com.kbi.identity.application.port.in.RecoveryDueUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the durable timers of the recoveries, each within 60 seconds (PRD-005 NFR-004). */
@Component
public class RecoveryScheduler {
  private final RecoveryDueUseCase recoveries;

  /** Creates it from its collaborators. */
  public RecoveryScheduler(RecoveryDueUseCase recoveries) {
    this.recoveries = recoveries;
  }

  @Scheduled(fixedDelayString = "${identity.jobs.due-interval:10s}")
  void runDue() {
    recoveries.runDue();
  }

  @Scheduled(fixedDelayString = "${identity.jobs.owner-check-interval:2s}")
  void checkOwners() {
    recoveries.checkOwners();
  }
}
