package com.kbi.notification.adapter.out.metrics;

import com.kbi.notification.application.port.out.Signals;
import com.kbi.notification.domain.Channel;
import com.kbi.notification.domain.SendResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** Counts what happens, without any value of a customer. */
public class MicrometerSignals implements Signals {
  private final MeterRegistry registry;

  private final Counter unreached;

  /** Creates the signals from the registry. */
  public MicrometerSignals(MeterRegistry registry) {
    this.registry = registry;
    // Present from the start, so that the alert sees the first increase.
    this.unreached = registry.counter("kbi.notification.waits.unreached");
  }

  @Override
  public void tried(Channel channel, SendResult result) {
    registry
        .counter("kbi.notification.tries", "channel", channel.name(), "result", result.name())
        .increment();
  }

  @Override
  public void erased() {
    registry.counter("kbi.notification.erasures").increment();
  }

  @Override
  public void waitUnreached() {
    unreached.increment();
  }
}
