package com.kbi.integration.adapter.out.metrics;

import com.kbi.integration.application.port.out.Signals;
import com.kbi.integration.domain.Adapter;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Outcome;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import java.time.Duration;
import java.util.List;

/** Counters and times of the calls; never data of an operation (PRD-002 NFR-005). */
public class MicrometerSignals implements Signals {
  private static final List<String> REFUSALS = List.of("signature", "unknown", "rate", "invalid");

  private final MeterRegistry registry;

  /** Creates the signals and registers the counters that start at zero. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
    registry.counter("kbi.integration.erasures");
    registry.counter("kbi.integration.outcomes.unknown");
    REFUSALS.forEach(
        reason -> registry.counter("kbi.integration.callbacks.rejected", "reason", reason));
    for (Adapter adapter : Adapter.values()) {
      registry.counter("kbi.integration.credentials.next", "adapter", adapter.id());
    }
  }

  @Override
  public void finished(Operation operation, Outcome outcome, Duration took) {
    Tags tags = Tags.of("adapter", operation.adapter().id(), "operation", operation.id());
    registry.counter("kbi.integration.calls", tags.and("outcome", outcome.name())).increment();
    registry.timer("kbi.integration.calls.duration", tags).record(took);
    if (outcome == Outcome.OUTCOME_UNKNOWN) {
      registry.counter("kbi.integration.outcomes.unknown").increment();
    }
  }

  @Override
  public void callbackRejected(String reason) {
    registry.counter("kbi.integration.callbacks.rejected", "reason", reason).increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.integration.erasures").increment();
  }

  /** The current credential of an adapter was refused and the next one was used. */
  public void nextCredentialUsed(Adapter adapter) {
    registry.counter("kbi.integration.credentials.next", "adapter", adapter.id()).increment();
  }
}
