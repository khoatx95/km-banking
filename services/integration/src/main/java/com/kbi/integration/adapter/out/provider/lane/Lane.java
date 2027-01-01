package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.Limits;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.ProviderFailureException;
import com.kbi.integration.domain.Reply;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import org.jspecify.annotations.Nullable;

/**
 * The limits of one operation, in the order of PRD-002 FR-003: concurrency limit, total limit,
 * retry, request rate, circuit breaker, attempt limit, provider call. The breaker thus counts each
 * attempt, and each attempt counts toward the rate.
 */
final class Lane {
  private static final Duration FIRST_WAIT = Duration.ofMillis(200);
  private static final Duration BUSY_WAIT = Duration.ofSeconds(1);
  private static final Duration FAILED_WAIT = Duration.ofSeconds(5);

  private final Operation operation;
  private final Limits limits;
  private final Duration openFor;
  private final ExecutorService executor;
  private final Bulkhead bulkhead;
  private final RateLimiter rate;
  private final CircuitBreaker breaker;
  private final Retry retry;

  Lane(
      Operation operation,
      Limits limits,
      BreakerSettings settings,
      RateLimiter rate,
      ExecutorService executor) {
    this.operation = operation;
    this.limits = limits;
    this.openFor = settings.openFor();
    this.rate = rate;
    this.executor = executor;
    this.bulkhead =
        Bulkhead.of(
            operation.id(),
            BulkheadConfig.custom()
                .maxConcurrentCalls(limits.concurrency())
                // A full lane has no queue.
                .maxWaitDuration(Duration.ZERO)
                .build());
    this.breaker = newBreaker(operation.id(), settings);
    this.retry = newRetry(operation, limits);
  }

  private static CircuitBreaker newBreaker(String name, BreakerSettings settings) {
    var breaker =
        CircuitBreaker.of(
            name,
            CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.TIME_BASED)
                .slidingWindowSize((int) settings.window().toSeconds())
                .minimumNumberOfCalls(settings.minimumCalls())
                .failureRateThreshold(settings.failureRate())
                .waitDurationInOpenState(settings.openFor())
                .permittedNumberOfCallsInHalfOpenState(settings.trialCalls())
                .build());
    // The library would close it with some trial calls failed; every one of them has to succeed.
    breaker
        .getEventPublisher()
        .onError(failed -> {
          if (breaker.getState() == CircuitBreaker.State.HALF_OPEN) {
            breaker.transitionToOpenState();
          }
        });
    return breaker;
  }

  private static Retry newRetry(Operation operation, Limits limits) {
    IntervalFunction backoff = IntervalFunction.ofExponentialRandomBackoff(FIRST_WAIT, 2.0, 0.5);
    return Retry.of(
        operation.id(),
        RetryConfig.<Object>custom()
            .maxAttempts(operation.safeToRepeat() ? limits.attempts() : 1)
            .retryOnException(failure ->
                failure instanceof ProviderFailureException failed
                    && failed.failure().retryable(operation.safeToRepeat())
                    && fits(failed.retryAfter(), limits.totalLimit()))
            .intervalBiFunction((attempt, result) -> {
              long wait = backoff.apply(attempt);
              if (result.isLeft()
                  && result.getLeft() instanceof ProviderFailureException failed
                  && failed.retryAfter() != null) {
                return Math.max(wait, failed.retryAfter().toMillis());
              }
              return wait;
            })
            .build());
  }

  private static boolean fits(@Nullable Duration wait, Duration total) {
    return wait == null || wait.compareTo(total) < 0;
  }

  CircuitBreaker breaker() {
    return breaker;
  }

  Bulkhead bulkhead() {
    return bulkhead;
  }

  <T> Reply<T> run(IntFunction<Answer<T>> call) {
    if (!bulkhead.tryAcquirePermission()) {
      return Reply.without(Outcome.UNAVAILABLE, "lane-full", 0, BUSY_WAIT);
    }
    var attempts = new AtomicInteger();
    Future<Answer<T>> running =
        executor.submit(() -> retry.executeCallable(() -> attempt(call, attempts)));
    try {
      return Reply.of(
          running.get(limits.totalLimit().toMillis(), TimeUnit.MILLISECONDS), attempts.get());
    } catch (TimeoutException total) {
      running.cancel(true);
      return failed(Failure.TIMEOUT, attempts.get(), null);
    } catch (ExecutionException failure) {
      return refused(failure.getCause(), attempts.get());
    } catch (InterruptedException stopped) {
      running.cancel(true);
      Thread.currentThread().interrupt();
      return failed(Failure.TIMEOUT, attempts.get(), null);
    } finally {
      bulkhead.onComplete();
    }
  }

  private <T> Reply<T> refused(@Nullable Throwable cause, int attempts) {
    if (cause instanceof ProviderFailureException failed) {
      return failed(failed.failure(), attempts, failed.retryAfter());
    }
    if (cause instanceof CallNotPermittedException) {
      return Reply.without(Outcome.UNAVAILABLE, "breaker-open", attempts, openFor);
    }
    if (cause instanceof RequestNotPermitted) {
      return Reply.without(Outcome.UNAVAILABLE, "rate-limited", attempts, BUSY_WAIT);
    }
    throw new IllegalStateException("the provider client failed", cause);
  }

  private <T> Reply<T> failed(Failure failure, int attempts, @Nullable Duration retryAfter) {
    // With nothing sent, nothing can have happened.
    Outcome outcome =
        attempts == 0 ? Outcome.UNAVAILABLE : failure.outcome(operation.safeToRepeat());
    Duration wait =
        outcome == Outcome.UNAVAILABLE ? (retryAfter == null ? FAILED_WAIT : retryAfter) : null;
    String code = "provider-" + failure.name().toLowerCase(Locale.ROOT).replace('_', '-');
    return Reply.without(outcome, code, attempts, wait);
  }

  private <T> Answer<T> attempt(IntFunction<Answer<T>> call, AtomicInteger attempts)
      throws InterruptedException {
    RateLimiter.waitForPermission(rate);
    breaker.acquirePermission();
    int number = attempts.incrementAndGet();
    long started = System.nanoTime();
    Future<Answer<T>> sent = executor.submit(() -> call.apply(number));
    Throwable cause;
    try {
      Answer<T> answer = sent.get(limits.attemptLimit().toMillis(), TimeUnit.MILLISECONDS);
      breaker.onSuccess(System.nanoTime() - started, TimeUnit.NANOSECONDS);
      return answer;
    } catch (TimeoutException slow) {
      sent.cancel(true);
      throw counted(new ProviderFailureException(Failure.TIMEOUT, slow), started);
    } catch (InterruptedException stopped) {
      // The total limit ended this attempt: it took too long as well.
      sent.cancel(true);
      counted(new ProviderFailureException(Failure.TIMEOUT, stopped), started);
      throw stopped;
    } catch (ExecutionException failure) {
      cause = failure.getCause();
    }
    if (cause instanceof ProviderFailureException failed) {
      throw counted(failed, started);
    }
    breaker.onError(System.nanoTime() - started, TimeUnit.NANOSECONDS, cause);
    throw new IllegalStateException("the provider client failed", cause);
  }

  private ProviderFailureException counted(ProviderFailureException failed, long started) {
    long took = System.nanoTime() - started;
    if (failed.failure().countsForBreaker()) {
      breaker.onError(took, TimeUnit.NANOSECONDS, failed);
    } else {
      breaker.onSuccess(took, TimeUnit.NANOSECONDS);
    }
    return failed;
  }
}
