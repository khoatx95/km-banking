package com.kbi.identity.adapter.out.metrics;

import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.domain.Objection;
import com.kbi.identity.domain.RecoveryStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/** The metrics of the recoveries, without personal data in labels (PRD-005). */
public class MicrometerRecoverySignals implements RecoverySignals {
  private final MeterRegistry metrics;
  private final AtomicLong overdue = new AtomicLong();

  /** Creates it from its collaborators. */
  public MicrometerRecoverySignals(MeterRegistry metrics) {
    this.metrics = metrics;
    Gauge.builder("kbi.identity.recoveries.overdue", overdue, AtomicLong::doubleValue)
        .register(metrics);
    // Registered at once, so that the first objection is a change that an alert sees.
    for (Objection.Source source : Objection.Source.values()) {
      metrics.counter("kbi.identity.recoveries.objections", "source", source.name());
    }
  }

  @Override
  public void started() {
    metrics.counter("kbi.identity.recoveries.started").increment();
  }

  @Override
  public void finished(RecoveryStatus status) {
    metrics.counter("kbi.identity.recoveries.finished", "status", status.name()).increment();
  }

  @Override
  public void objected(Objection.Source source) {
    metrics.counter("kbi.identity.recoveries.objections", "source", source.name()).increment();
  }

  @Override
  public void took(RecoveryStatus step, Duration duration) {
    metrics.timer("kbi.identity.recoveries.duration", "step", step.name()).record(duration);
  }

  @Override
  public void twoAccounts() {
    metrics.counter("kbi.identity.recoveries.two.accounts").increment();
  }

  @Override
  public void overdue(long recoveries) {
    overdue.set(recoveries);
  }
}
