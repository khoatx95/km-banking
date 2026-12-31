package com.kbi.console.adapter.in.scheduling;

import com.kbi.console.application.port.in.CleanUpUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Removes ended sessions and sign-ins each minute (SAD-004). */
@Component
public class UpkeepScheduler {
  private final CleanUpUseCase cleanUp;

  /** Creates the scheduler. */
  public UpkeepScheduler(CleanUpUseCase cleanUp) {
    this.cleanUp = cleanUp;
  }

  @Scheduled(fixedDelayString = "${console.upkeep-interval:PT1M}")
  void removeEnded() {
    cleanUp.removeEnded();
  }
}
