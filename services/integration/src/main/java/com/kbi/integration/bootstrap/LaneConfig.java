package com.kbi.integration.bootstrap;

import com.kbi.integration.adapter.out.provider.lane.BreakerSettings;
import com.kbi.integration.adapter.out.provider.lane.LaneSettings;
import com.kbi.integration.adapter.out.provider.lane.Lanes;
import com.kbi.integration.domain.Adapter;
import com.kbi.integration.domain.Limits;
import com.kbi.integration.domain.Operation;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The limits of every operation: those of PRD-002, changed where the configuration says so. */
@Configuration(proxyBeanMethods = false)
class LaneConfig {
  @Bean
  Lanes lanes(ServiceProperties properties, MeterRegistry metrics) {
    Map<Operation, Limits> limits = new EnumMap<>(Operation.class);
    for (Operation operation : Operation.values()) {
      limits.put(operation, limits(properties, operation));
    }
    Map<Adapter, Integer> rates = new EnumMap<>(Adapter.class);
    for (Adapter adapter : Adapter.values()) {
      var chosen = properties.adapters().get(adapter.id());
      rates.put(adapter, chosen == null ? 50 : chosen.ratePerSecond());
    }
    var breaker = properties.breaker();
    return new Lanes(
        new LaneSettings(
            limits,
            rates,
            new BreakerSettings(
                breaker.window(),
                breaker.minimumCalls(),
                breaker.failureRate(),
                breaker.openFor(),
                breaker.trialCalls())),
        metrics);
  }

  private static Limits limits(ServiceProperties properties, Operation operation) {
    Limits defaults = operation.limits();
    var change = properties.lanes().get(operation.id());
    if (change == null) {
      return defaults;
    }
    return new Limits(
        Objects.requireNonNullElse(change.attemptLimit(), defaults.attemptLimit()),
        Objects.requireNonNullElse(change.attempts(), defaults.attempts()),
        Objects.requireNonNullElse(change.totalLimit(), defaults.totalLimit()),
        Objects.requireNonNullElse(change.concurrency(), defaults.concurrency()));
  }
}
