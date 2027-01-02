package com.kbi.document.adapter.out.metrics;

import com.kbi.document.application.port.out.Signals;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.SigningState;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** Counts without labels that could name a person. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  private final AtomicInteger overdue;

  /** Creates the signals from the registry. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
    this.overdue = registry.gauge("kbi.document.recoveries.overdue", new AtomicInteger());
  }

  @Override
  public void fileStored(FileKind kind) {
    registry.counter("kbi.document.files", "kind", lower(kind.name())).increment();
  }

  @Override
  public void fileRead(String reader) {
    registry.counter("kbi.document.reads", "reader", reader).increment();
  }

  @Override
  public void signing(SigningState state) {
    registry.counter("kbi.document.signings", "state", lower(state.name())).increment();
  }

  @Override
  public void signingPostponed() {
    registry.counter("kbi.document.signings.postponed").increment();
  }

  @Override
  public void termsRefused() {
    registry.counter("kbi.document.terms.refused").increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.document.erasures").increment();
  }

  @Override
  public void recoveryErased() {
    registry.counter("kbi.document.recovery.erasures").increment();
  }

  @Override
  public void recoveriesOverdue(int recoveries) {
    overdue.set(recoveries);
  }

  private static String lower(String name) {
    return name.toLowerCase(Locale.ROOT);
  }
}
