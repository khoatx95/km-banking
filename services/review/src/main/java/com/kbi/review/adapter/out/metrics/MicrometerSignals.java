package com.kbi.review.adapter.out.metrics;

import com.kbi.review.application.port.out.Signals;
import com.kbi.review.domain.Outcome;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** Counts without labels that could name a person. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;
  private final AtomicInteger late;
  private final AtomicInteger overdue;

  /** Creates the signals from the registry. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
    this.late = registry.gauge("kbi.review.cases.late", new AtomicInteger());
    this.overdue = registry.gauge("kbi.review.recoveries.overdue", new AtomicInteger());
  }

  @Override
  public void opened() {
    registry.counter("kbi.review.cases.opened").increment();
  }

  @Override
  public void decided(Outcome outcome, boolean inTime) {
    registry
        .counter(
            "kbi.review.cases.decided",
            "outcome",
            outcome.name().toLowerCase(Locale.ROOT),
            "in_time",
            Boolean.toString(inTime))
        .increment();
  }

  @Override
  public void valueOpened() {
    registry.counter("kbi.review.values.opened").increment();
  }

  @Override
  public void late(int cases) {
    late.set(cases);
  }

  @Override
  public void casePostponed() {
    registry.counter("kbi.review.cases.postponed").increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.review.erasures").increment();
  }

  @Override
  public void recoveryErased() {
    registry.counter("kbi.review.recovery.erasures").increment();
  }

  @Override
  public void recoveriesOverdue(int recoveries) {
    overdue.set(recoveries);
  }
}
