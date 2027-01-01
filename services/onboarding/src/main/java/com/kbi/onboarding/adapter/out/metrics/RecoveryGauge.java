package com.kbi.onboarding.adapter.out.metrics;

import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.ApplicationStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;

/**
 * The applications that wait for an operator, and those whose compensation takes too long, read
 * from the database so that every instance reports the same (PRD-001 Metrics).
 */
public class RecoveryGauge {
  /** A compensation that lasts longer raises an alert (SAD-001). */
  private static final Duration COMPENSATION_LIMIT = Duration.ofHours(1);

  /** Registers the gauges. */
  public RecoveryGauge(MeterRegistry registry, Workflows workflows, Clock clock) {
    Gauge.builder(
            "kbi.onboarding.recovery.waiting",
            () -> workflows.inStatusSince(ApplicationStatus.MANUAL_RECOVERY, clock.instant()))
        .strongReference(true)
        .register(registry);
    Gauge.builder(
            "kbi.onboarding.compensation.stuck",
            () ->
                workflows.inStatusSince(
                    ApplicationStatus.COMPENSATING, clock.instant().minus(COMPENSATION_LIMIT)))
        .strongReference(true)
        .register(registry);
  }
}
