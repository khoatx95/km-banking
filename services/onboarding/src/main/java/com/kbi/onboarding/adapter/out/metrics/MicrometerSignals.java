package com.kbi.onboarding.adapter.out.metrics;

import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.domain.ApplicationStatus;
import com.kbi.onboarding.domain.Step;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Locale;

/** The metrics of PRD-001, without personal data in any label. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  /** Creates the signals and registers the counters that start at zero. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
    registry.counter("kbi.onboarding.applications.started");
    registry.counter("kbi.onboarding.erasures");
  }

  @Override
  public void started() {
    registry.counter("kbi.onboarding.applications.started").increment();
  }

  @Override
  public void finished(ApplicationStatus status) {
    registry.counter("kbi.onboarding.applications.finished", "status", label(status)).increment();
  }

  @Override
  public void timedOut(ApplicationStatus status) {
    registry.counter("kbi.onboarding.steps.timeouts", "step", label(status)).increment();
  }

  @Override
  public void answered(Step step, Duration took) {
    registry.timer("kbi.onboarding.steps.duration", "step", step.code()).record(took);
  }

  @Override
  public void erased() {
    registry.counter("kbi.onboarding.erasures").increment();
  }

  private static String label(ApplicationStatus status) {
    return status.name().toLowerCase(Locale.ROOT);
  }
}
