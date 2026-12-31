package com.kbi.bff.adapter.out.metrics;

import com.kbi.bff.application.port.out.Signals;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Signals as metrics and log lines without any value of a customer. */
public class MicrometerSignals implements Signals {
  private static final Logger LOG = LoggerFactory.getLogger(MicrometerSignals.class);

  private final MeterRegistry metrics;

  /** Creates the signals. */
  public MicrometerSignals(MeterRegistry metrics) {
    this.metrics = metrics;
  }

  @Override
  public void termsDiffer() {
    metrics.counter("kbi.bff.terms.mismatches").increment();
    LOG.error("the text of the terms does not have the digest that is sent for signing");
  }
}
