package com.kbi.review.adapter.in.scheduling;

import com.kbi.review.application.port.in.CheckpointUseCase;
import com.kbi.review.application.port.in.CleanUpUseCase;
import com.kbi.review.application.port.in.EraseExpiredUseCase;
import com.kbi.review.application.port.in.LatenessUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The audit checkpoint and the age of the cases each minute, and the daily jobs. */
@Component
public class UpkeepScheduler {
  private static final Logger LOG = LoggerFactory.getLogger(UpkeepScheduler.class);

  private final CheckpointUseCase checkpoint;
  private final EraseExpiredUseCase erasure;
  private final CleanUpUseCase cleanUp;
  private final LatenessUseCase lateness;

  /** Creates the upkeep scheduler from its collaborators. */
  public UpkeepScheduler(
      CheckpointUseCase checkpoint,
      EraseExpiredUseCase erasure,
      CleanUpUseCase cleanUp,
      LatenessUseCase lateness) {
    this.checkpoint = checkpoint;
    this.erasure = erasure;
    this.cleanUp = cleanUp;
    this.lateness = lateness;
  }

  @Scheduled(fixedDelayString = "${review.jobs.checkpoint-interval:1m}")
  void publishCheckpoint() {
    checkpoint.checkpoint();
  }

  @Scheduled(fixedDelayString = "${review.jobs.lateness-interval:1m}")
  void measureLateness() {
    lateness.measureLateness();
  }

  @Scheduled(fixedDelayString = "${review.jobs.overdue-interval:1m}")
  void measureOverdue() {
    erasure.measureOverdue();
  }

  @Scheduled(cron = "${review.jobs.erasure-cron:0 30 2 * * *}", zone = "UTC")
  void eraseExpired() {
    int erased = erasure.eraseExpired();
    if (erased > 0) {
      LOG.info("erased {} applications whose record period ended", erased);
    }
  }

  @Scheduled(cron = "${review.jobs.cleanup-cron:0 0 3 * * *}", zone = "UTC")
  void cleanUpMessages() {
    cleanUp.cleanUp();
  }
}
