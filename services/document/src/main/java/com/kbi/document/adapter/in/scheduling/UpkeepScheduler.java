package com.kbi.document.adapter.in.scheduling;

import com.kbi.document.application.port.in.CheckpointUseCase;
import com.kbi.document.application.port.in.CleanUpUseCase;
import com.kbi.document.application.port.in.DeleteObjectsUseCase;
import com.kbi.document.application.port.in.EraseExpiredUseCase;
import com.kbi.document.application.port.in.SigningUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The audit checkpoint, the signings and deletions that wait, the daily erasure and the daily
 * clean-up.
 */
@Component
public class UpkeepScheduler {
  private static final Logger LOG = LoggerFactory.getLogger(UpkeepScheduler.class);

  private final CheckpointUseCase checkpoint;
  private final EraseExpiredUseCase erasure;
  private final CleanUpUseCase cleanUp;
  private final SigningUseCase signings;
  private final DeleteObjectsUseCase deletions;

  /** Creates the upkeep scheduler from its collaborators. */
  public UpkeepScheduler(
      CheckpointUseCase checkpoint,
      EraseExpiredUseCase erasure,
      CleanUpUseCase cleanUp,
      SigningUseCase signings,
      DeleteObjectsUseCase deletions) {
    this.checkpoint = checkpoint;
    this.erasure = erasure;
    this.cleanUp = cleanUp;
    this.signings = signings;
    this.deletions = deletions;
  }

  @Scheduled(fixedDelayString = "${document.jobs.signing-interval:30s}")
  void finishSignings() {
    signings.finishConfirmed();
  }

  @Scheduled(fixedDelayString = "${document.jobs.deletion-interval:1m}")
  void deleteObjects() {
    int deleted = deletions.deletePending();
    if (deleted > 0) {
      LOG.info("deleted {} objects of erased applications", deleted);
    }
  }

  @Scheduled(fixedDelayString = "${document.jobs.checkpoint-interval:1m}")
  void publishCheckpoint() {
    checkpoint.checkpoint();
  }

  @Scheduled(fixedDelayString = "${document.jobs.overdue-interval:1m}")
  void measureOverdue() {
    erasure.measureOverdue();
  }

  @Scheduled(cron = "${document.jobs.erasure-cron:0 30 2 * * *}", zone = "UTC")
  void eraseExpired() {
    int erased = erasure.eraseExpired();
    if (erased > 0) {
      LOG.info("erased {} applications whose record period ended", erased);
    }
  }

  @Scheduled(cron = "${document.jobs.cleanup-cron:0 0 3 * * *}", zone = "UTC")
  void cleanUpMessages() {
    cleanUp.cleanUp();
  }
}
