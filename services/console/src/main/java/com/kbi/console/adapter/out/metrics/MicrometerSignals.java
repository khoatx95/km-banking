package com.kbi.console.adapter.out.metrics;

import com.kbi.console.application.port.out.Signals;
import com.kbi.console.domain.Refusal;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;

/** Counters of sign-ins and sessions; no label names a person. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  /** Creates the signals. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void signedIn() {
    registry.counter("console.sign_ins", "result", "accepted").increment();
  }

  @Override
  public void signInRefused(Refusal why) {
    registry.counter("console.sign_ins", "result", why.name().toLowerCase(Locale.ROOT)).increment();
  }

  @Override
  public void sessionEnded(boolean signedOut) {
    registry
        .counter("console.sessions.ended", "cause", signedOut ? "sign_out" : "limit")
        .increment();
  }
}
