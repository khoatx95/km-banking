package com.kbi.audit.adapter.in.scheduling;

import com.kbi.audit.application.model.GapReport;
import com.kbi.audit.application.model.VerificationResult;
import com.kbi.audit.application.port.in.DetectGapsUseCase;
import com.kbi.audit.application.port.in.SignChainUseCase;
import com.kbi.audit.application.port.in.VerifyChainUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Gap detection, signing and verification. Times are UTC. */
@Component
public class EvidenceScheduler {
  private static final Logger LOG = LoggerFactory.getLogger(EvidenceScheduler.class);

  private final DetectGapsUseCase gaps;
  private final SignChainUseCase signing;
  private final VerifyChainUseCase verification;

  /** Creates the evidence scheduler from its collaborators. */
  public EvidenceScheduler(
      DetectGapsUseCase gaps, SignChainUseCase signing, VerifyChainUseCase verification) {
    this.gaps = gaps;
    this.signing = signing;
    this.verification = verification;
  }

  @Scheduled(fixedDelayString = "${audit.jobs.gap-interval:30s}")
  void detectGaps() {
    GapReport report = gaps.detect();
    report
        .lost()
        .forEach(progress ->
            LOG.error(
                "audit event missing: service {} number {}",
                progress.service(),
                progress.complete() + 1));
    report
        .silent()
        .forEach(service -> LOG.warn("no audit checkpoint from {} for 5 minutes", service));
  }

  @EventListener(ApplicationReadyEvent.class)
  @Scheduled(cron = "${audit.jobs.sign-cron:0 40 23 * * *}", zone = "UTC")
  void sign() {
    try {
      signing.signToday();
    } catch (RuntimeException failed) {
      // The hourly retry signs the day; the verifier reports a day that stays unsigned.
      LOG.error("the chain could not be signed", failed);
    }
  }

  @Scheduled(cron = "${audit.jobs.sign-retry-cron:0 55 * * * *}", zone = "UTC")
  void signRetry() {
    sign();
  }

  @Scheduled(cron = "${audit.jobs.verify-cron:0 10 1 * * *}", zone = "UTC")
  void verify() {
    VerificationResult result = verification.verify();
    if (result.passed()) {
      LOG.info("the audit log verified up to position {}", result.checkedTo());
    } else {
      LOG.error("the audit log failed verification: {}", result.difference());
    }
  }
}
