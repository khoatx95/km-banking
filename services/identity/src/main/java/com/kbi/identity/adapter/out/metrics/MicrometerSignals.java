package com.kbi.identity.adapter.out.metrics;

import com.kbi.identity.application.port.out.Signals;
import io.micrometer.core.instrument.MeterRegistry;

/** Counts without labels that could name a person. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  /** Creates the signals from the registry. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void codeRequested() {
    count("kbi.identity.codes.requested");
  }

  @Override
  public void codeLimited() {
    count("kbi.identity.codes.limited");
  }

  @Override
  public void stepTokenIssued() {
    count("kbi.identity.step.tokens");
  }

  @Override
  public void proofRefused() {
    count("kbi.identity.proofs.refused");
  }

  @Override
  public void erased() {
    count("kbi.identity.erasures");
  }

  private void count(String name) {
    registry.counter(name).increment();
  }
}
