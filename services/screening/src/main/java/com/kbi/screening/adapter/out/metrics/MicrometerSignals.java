package com.kbi.screening.adapter.out.metrics;

import com.kbi.screening.application.port.out.Signals;
import com.kbi.screening.domain.Outcome;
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
  public void screened(Outcome outcome) {
    registry
        .counter("kbi.screening.checks", "outcome", outcome.name().toLowerCase(Locale.ROOT))
        .increment();
  }

  @Override
  public void screeningPostponed() {
    registry.counter("kbi.screening.checks.postponed").increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.screening.erasures").increment();
  }
}
