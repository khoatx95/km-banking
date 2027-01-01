package com.kbi.provisioning.adapter.in.scheduling;

import com.kbi.provisioning.application.port.in.CheckpointUseCase;
import com.kbi.provisioning.application.port.in.CleanUpUseCase;
import com.kbi.provisioning.application.port.in.EraseExpiredUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The audit checkpoint each minute, and the daily jobs. */
@Component
public class UpkeepScheduler {
  private static final Logger LOG = LoggerFactory.getLogger(UpkeepScheduler.class);

  private final CheckpointUseCase checkpoint;
  private final EraseExpiredUseCase erasure;
  private final CleanUpUseCase cleanUp;

  /** Creates the upkeep scheduler from its collaborators. */
  public UpkeepScheduler(
      CheckpointUseCase checkpoint, EraseExpiredUseCase erasure, CleanUpUseCase cleanUp) {
    this.checkpoint = checkpoint;
    this.erasure = erasure;
    this.cleanUp = cleanUp;
  }

  @Scheduled(fixedDelayString = "${provisioning.jobs.checkpoint-interval:1m}")
  void publishCheckpoint() {
    checkpoint.checkpoint();
  }

  @Scheduled(cron = "${provisioning.jobs.erasure-cron:0 30 2 * * *}", zone = "UTC")
  void eraseExpired() {
    int erased = erasure.eraseExpired();
    if (erased > 0) {
      LOG.info("erased {} applications whose record period ended", erased);
    }
  }

  @Scheduled(cron = "${provisioning.jobs.cleanup-cron:0 0 3 * * *}", zone = "UTC")
  void cleanUpMessages() {
    cleanUp.cleanUp();
  }
}
