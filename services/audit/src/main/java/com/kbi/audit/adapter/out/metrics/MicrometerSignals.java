package com.kbi.audit.adapter.out.metrics;

import com.kbi.audit.application.port.out.AuditSignals;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/** The metrics of PRD-003 Rollout and Metrics. */
public class MicrometerSignals implements AuditSignals {
  private final MeterRegistry registry;
  private final AtomicInteger lost = new AtomicInteger();
  private final AtomicInteger silent = new AtomicInteger();
  private final AtomicInteger overdue = new AtomicInteger();

  /** Creates the micrometer signals from its collaborators. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
    registry.gauge("kbi.audit.sequence.gaps", lost);
    registry.gauge("kbi.audit.sources.silent", silent);
    registry.gauge("kbi.audit.erasure.overdue", overdue);
    registry.counter("kbi.audit.verification.failures");
  }

  @Override
  public void recorded(String service, Duration delay) {
    registry.counter("kbi.audit.entries.recorded", "source", service).increment();
    registry.timer("kbi.audit.entries.delay", "source", service).record(delay);
  }

  @Override
  public void gaps(int lostSources, int silentSources) {
    lost.set(lostSources);
    silent.set(silentSources);
  }

  @Override
  public void verificationFailed() {
    registry.counter("kbi.audit.verification.failures").increment();
  }

  @Override
  public void erasuresOverdue(int count) {
    overdue.set(count);
  }
}
