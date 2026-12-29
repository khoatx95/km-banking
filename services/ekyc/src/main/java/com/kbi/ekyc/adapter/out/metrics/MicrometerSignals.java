package com.kbi.ekyc.adapter.out.metrics;

import com.kbi.ekyc.application.port.out.Signals;
import com.kbi.ekyc.domain.Outcome;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;

/** Counts without labels that could name a person. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  /** Creates the signals from the registry. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void checked(Outcome outcome) {
    registry
        .counter("kbi.ekyc.checks", "outcome", outcome.name().toLowerCase(Locale.ROOT))
        .increment();
  }

  @Override
  public void checkPostponed() {
    registry.counter("kbi.ekyc.checks.postponed").increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.ekyc.erasures").increment();
  }
}
