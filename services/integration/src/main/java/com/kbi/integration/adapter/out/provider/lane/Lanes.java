package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.domain.Adapter;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Reply;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;

/** One lane for each operation, so that a stopped provider uses up only its own share. */
public class Lanes implements AutoCloseable {
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
  private final Map<Operation, Lane> lanes = new EnumMap<>(Operation.class);

  /** Builds the lanes and their gauges. */
  public Lanes(LaneSettings settings, MeterRegistry metrics) {
    Map<Adapter, RateLimiter> rates = new EnumMap<>(Adapter.class);
    for (Adapter adapter : Adapter.values()) {
      rates.put(adapter, rate(adapter, settings));
    }
    for (Operation operation : Operation.values()) {
      Lane lane =
          new Lane(
              operation,
              Objects.requireNonNull(settings.limits().get(operation)),
              settings.breaker(),
              Objects.requireNonNull(rates.get(operation.adapter())),
              executor);
      lanes.put(operation, lane);
      gauges(operation, lane, metrics);
    }
  }

  private static RateLimiter rate(Adapter adapter, LaneSettings settings) {
    return RateLimiter.of(
        adapter.id(),
        RateLimiterConfig.custom()
            .limitForPeriod(Objects.requireNonNull(settings.ratePerSecond().get(adapter)))
            .limitRefreshPeriod(Duration.ofSeconds(1))
            .timeoutDuration(Duration.ZERO)
            .build());
  }

  private static void gauges(Operation operation, Lane lane, MeterRegistry metrics) {
    var tags = Tags.of("adapter", operation.adapter().id(), "operation", operation.id());
    Gauge.builder(
            "kbi.integration.breaker.state",
            lane,
            measured -> measured.breaker().getState().getOrder())
        .tags(tags)
        .register(metrics);
    Gauge.builder(
            "kbi.integration.permits.used",
            lane,
            measured ->
                measured.bulkhead().getBulkheadConfig().getMaxConcurrentCalls()
                    - measured.bulkhead().getMetrics().getAvailableConcurrentCalls())
        .tags(tags)
        .register(metrics);
  }

  /**
   * Runs the call within the limits of the operation.
   *
   * @param call the provider call; it gets the number of the attempt, from 1
   */
  public <T> Reply<T> run(Operation operation, IntFunction<Answer<T>> call) {
    return Objects.requireNonNull(lanes.get(operation)).run(call);
  }

  @Override
  public void close() {
    executor.shutdownNow();
  }
}
