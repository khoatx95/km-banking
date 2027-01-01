package com.kbi.audit.adapter.in.scheduling;

import com.kbi.audit.application.port.in.CleanUpUseCase;
import com.kbi.audit.application.port.in.MonitorErasureUseCase;
import com.kbi.audit.application.port.in.RemoveExpiredPeriodsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Erasure monitoring, record periods and message bookkeeping. */
@Component
public class UpkeepScheduler {
  private static final Logger LOG = LoggerFactory.getLogger(UpkeepScheduler.class);

  private final MonitorErasureUseCase erasures;
  private final RemoveExpiredPeriodsUseCase periods;
  private final CleanUpUseCase cleanUp;

  /** Creates the upkeep scheduler from its collaborators. */
  public UpkeepScheduler(
      MonitorErasureUseCase erasures, RemoveExpiredPeriodsUseCase periods, CleanUpUseCase cleanUp) {
    this.erasures = erasures;
    this.periods = periods;
    this.cleanUp = cleanUp;
  }

  @Scheduled(fixedDelayString = "${audit.jobs.erasure-interval:15m}")
  void monitorErasures() {
    erasures
        .check()
        .forEach(late ->
            LOG.error(
                "erasure of application {} is overdue in {}",
                late.applicationId(),
                late.missing()));
  }

  @Scheduled(cron = "${audit.jobs.retention-cron:0 30 2 * * *}", zone = "UTC")
  void removeExpiredPeriods() {
    periods.removeExpired().forEach(month -> LOG.info("removed the audit entries of {}", month));
  }

  @Scheduled(cron = "${audit.jobs.cleanup-cron:0 0 3 * * *}", zone = "UTC")
  void cleanUpMessages() {
    cleanUp.cleanUp();
  }
}
