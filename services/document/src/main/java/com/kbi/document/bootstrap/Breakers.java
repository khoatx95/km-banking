package com.kbi.document.bootstrap;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;

/** One breaker for each dependency: after half of the last 20 calls failed, 10 s without calls. */
final class Breakers {
  private Breakers() {}

  static CircuitBreaker of(String dependency) {
    return CircuitBreaker.of(
        dependency,
        CircuitBreakerConfig.custom()
            .slidingWindowSize(20)
            .minimumNumberOfCalls(10)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(10))
            .build());
  }
}
