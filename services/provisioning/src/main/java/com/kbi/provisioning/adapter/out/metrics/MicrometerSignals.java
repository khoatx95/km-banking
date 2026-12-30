package com.kbi.provisioning.adapter.out.metrics;

import com.kbi.provisioning.application.port.out.Signals;
import io.micrometer.core.instrument.MeterRegistry;

/** The measurements of the service in Micrometer. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  /** Creates the signals from the registry. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void tried(String outcome) {
    registry.counter("kbi.provisioning.tries", "outcome", outcome).increment();
  }

  @Override
  public void exhausted() {
    registry.counter("kbi.provisioning.requests.exhausted").increment();
  }

  @Override
  public void closed() {
    registry.counter("kbi.provisioning.accounts.closed").increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.provisioning.erasures").increment();
  }
}
