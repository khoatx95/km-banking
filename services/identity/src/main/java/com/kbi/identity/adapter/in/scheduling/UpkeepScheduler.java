package com.kbi.identity.adapter.in.scheduling;

import com.kbi.identity.application.port.in.CheckpointUseCase;
import com.kbi.identity.application.port.in.CleanUpUseCase;
import com.kbi.identity.application.port.in.EraseExpiredUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The audit checkpoint of each minute, the daily erasure and the daily clean-up. */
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

  @Scheduled(fixedDelayString = "${identity.jobs.checkpoint-interval:1m}")
  void publishCheckpoint() {
    checkpoint.checkpoint();
  }

  @Scheduled(fixedDelayString = "${identity.jobs.overdue-interval:1m}")
  void measureOverdue() {
    erasure.measureOverdue();
  }

  @Scheduled(cron = "${identity.jobs.erasure-cron:0 30 2 * * *}", zone = "UTC")
  void eraseExpired() {
    int erased = erasure.eraseExpired();
    if (erased > 0) {
      LOG.info("erased {} applications whose record period ended", erased);
    }
  }

  @Scheduled(cron = "${identity.jobs.cleanup-cron:0 0 3 * * *}", zone = "UTC")
  void cleanUpMessages() {
    cleanUp.cleanUp();
  }
}
