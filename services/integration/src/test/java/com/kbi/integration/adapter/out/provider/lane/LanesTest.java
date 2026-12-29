package com.kbi.integration.adapter.out.provider.lane;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.integration.domain.Adapter;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.Limits;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.ProviderFailureException;
import com.kbi.integration.domain.Reply;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/** The order of the limits and the breaker rule of PRD-002 FR-003 and FR-006. */
class LanesTest {
  private static Answer<String> answers(int attempt) {
    return new Answer<>(false, "p", "ok", List.of());
  }

  private static Answer<String> broken(int attempt) {
    throw new ProviderFailureException(Failure.SERVER_ERROR);
  }

  private static Lanes lanes(int ratePerSecond, Duration openFor) {
    Map<Operation, Limits> limits = new EnumMap<>(Operation.class);
    for (Operation operation : Operation.values()) {
      limits.put(operation, operation.limits());
    }
    Map<Adapter, Integer> rates = new EnumMap<>(Adapter.class);
    for (Adapter adapter : Adapter.values()) {
      rates.put(adapter, ratePerSecond);
    }
    var breaker = new BreakerSettings(Duration.ofSeconds(60), 4, 50, openFor, 2);
    return new Lanes(new LaneSettings(limits, rates, breaker), new SimpleMeterRegistry());
  }

  private static <T> Reply<T> run(Lanes lanes, IntFunction<Answer<T>> call) {
    return lanes.run(Operation.FIND_BY_REFERENCE, call);
  }

  @Test
  void oneFailedTrialOpensTheBreakerAgain() throws InterruptedException {
    try (Lanes lanes = lanes(1000, Duration.ofMillis(200))) {
      for (int call = 0; call < 4; call++) {
        assertThat(run(lanes, LanesTest::broken).outcome()).isEqualTo(Outcome.UNAVAILABLE);
      }
      assertThat(run(lanes, LanesTest::answers).reasonCodes()).containsExactly("breaker-open");
      Thread.sleep(300);

      assertThat(run(lanes, LanesTest::broken).reasonCodes())
          .containsExactly("provider-server-error");
      var refused = run(lanes, LanesTest::answers);

      assertThat(refused.reasonCodes()).containsExactly("breaker-open");
      assertThat(refused.attempts()).isZero();
      assertThat(refused.retryAfter()).isEqualTo(Duration.ofMillis(200));
    }
  }

  @Test
  void successfulTrialsCloseTheBreaker() throws InterruptedException {
    try (Lanes lanes = lanes(1000, Duration.ofMillis(200))) {
      for (int call = 0; call < 4; call++) {
        run(lanes, LanesTest::broken);
      }
      Thread.sleep(300);

      for (int call = 0; call < 5; call++) {
        assertThat(run(lanes, LanesTest::answers).outcome()).isEqualTo(Outcome.SUCCEEDED);
      }
    }
  }

  @Test
  void eachAttemptCountsTowardTheRate() {
    try (Lanes lanes = lanes(1, Duration.ofSeconds(1))) {
      assertThat(run(lanes, LanesTest::answers).outcome()).isEqualTo(Outcome.SUCCEEDED);

      var limited = run(lanes, LanesTest::answers);

      assertThat(limited.outcome()).isEqualTo(Outcome.UNAVAILABLE);
      assertThat(limited.reasonCodes()).containsExactly("rate-limited");
      assertThat(limited.attempts()).isZero();
    }
  }

  @Test
  void refusalOfTheDataDoesNotCountAgainstTheProvider() {
    try (Lanes lanes = lanes(1000, Duration.ofSeconds(30))) {
      for (int call = 0; call < 10; call++) {
        assertThat(
                run(
                        lanes,
                        attempt -> {
                          throw new ProviderFailureException(Failure.REJECTED);
                        })
                    .outcome())
            .isEqualTo(Outcome.INVALID_REQUEST);
      }
      assertThat(run(lanes, LanesTest::answers).outcome()).isEqualTo(Outcome.SUCCEEDED);
    }
  }
}
