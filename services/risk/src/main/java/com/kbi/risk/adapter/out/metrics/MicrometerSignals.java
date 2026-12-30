package com.kbi.risk.adapter.out.metrics;

import com.kbi.risk.application.port.out.Signals;
import com.kbi.risk.domain.Outcome;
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
  public void decided(Outcome outcome) {
    registry
        .counter("kbi.risk.decisions", "outcome", outcome.name().toLowerCase(Locale.ROOT))
        .increment();
  }

  @Override
  public void decisionPostponed() {
    registry.counter("kbi.risk.decisions.postponed").increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.risk.erasures").increment();
  }
}
