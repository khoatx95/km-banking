package com.kbi.onboarding.adapter.in.scheduling;

import com.kbi.onboarding.application.port.in.DueWorkUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Applies due timers and sends unanswered commands again, every 10 seconds (PRD-001 NFR-006). */
@Component
public class DueWorkScheduler {
  private final DueWorkUseCase dueWork;

  /** Creates the scheduler of due work. */
  public DueWorkScheduler(DueWorkUseCase dueWork) {
    this.dueWork = dueWork;
  }

  @Scheduled(fixedDelayString = "${onboarding.jobs.due-interval:10s}")
  void runDue() {
    dueWork.runDue();
  }
}
