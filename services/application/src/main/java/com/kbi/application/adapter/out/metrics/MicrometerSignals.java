package com.kbi.application.adapter.out.metrics;

import com.kbi.application.application.port.out.Signals;
import com.kbi.application.domain.DataSource;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;

/** Business counters. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  /** Creates the signals and registers the counters that start at zero. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
    for (DataSource source : DataSource.values()) {
      versions(source);
    }
    registry.counter("kbi.application.erasures");
  }

  @Override
  public void versionAdded(DataSource source) {
    versions(source).increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.application.erasures").increment();
  }

  private io.micrometer.core.instrument.Counter versions(DataSource source) {
    return registry.counter(
        "kbi.application.data.versions", "source", source.name().toLowerCase(Locale.ROOT));
  }
}
