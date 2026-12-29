package com.kbi.integration.adapter.in.scheduling;

import com.kbi.integration.application.port.in.CheckpointUseCase;
import com.kbi.integration.application.port.in.CleanUpUseCase;
import com.kbi.integration.application.port.in.EraseExpiredUseCase;
import com.kbi.integration.application.port.in.ResolveStaleUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The audit checkpoint, operations without an outcome, the daily erasure and clean-up. */
@Component
public class UpkeepScheduler {
  private static final Logger LOG = LoggerFactory.getLogger(UpkeepScheduler.class);

  private final CheckpointUseCase checkpoint;
  private final EraseExpiredUseCase erasure;
  private final CleanUpUseCase cleanUp;
  private final ResolveStaleUseCase stale;

  /** Creates the upkeep scheduler from its collaborators. */
  public UpkeepScheduler(
      CheckpointUseCase checkpoint,
      EraseExpiredUseCase erasure,
      CleanUpUseCase cleanUp,
      ResolveStaleUseCase stale) {
    this.checkpoint = checkpoint;
    this.erasure = erasure;
    this.cleanUp = cleanUp;
    this.stale = stale;
  }

  @Scheduled(fixedDelayString = "${integration.jobs.stale-interval:30s}")
  void resolveStaleOperations() {
    int resolved = stale.resolveStale();
    if (resolved > 0) {
      LOG.warn("marked {} operations without an outcome as unknown", resolved);
    }
  }

  @Scheduled(fixedDelayString = "${integration.jobs.checkpoint-interval:1m}")
  void publishCheckpoint() {
    checkpoint.checkpoint();
  }

  @Scheduled(cron = "${integration.jobs.erasure-cron:0 30 2 * * *}", zone = "UTC")
  void eraseExpired() {
    int erased = erasure.eraseExpired();
    if (erased > 0) {
      LOG.info("erased {} applications whose record period ended", erased);
    }
  }

  @Scheduled(cron = "${integration.jobs.cleanup-cron:0 0 3 * * *}", zone = "UTC")
  void cleanUpMessages() {
    cleanUp.cleanUp();
  }
}
