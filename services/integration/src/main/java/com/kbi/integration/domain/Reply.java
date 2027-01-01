package com.kbi.integration.domain;

import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What an operation answers its caller.
 *
 * @param outcome what happened at the provider
 * @param providerReference the provider's reference of the operation
 * @param result the capability's own result
 * @param reasonCodes neutral codes
 * @param attempts how many requests reached the provider client
 * @param retryAfter when the caller may repeat an unavailable operation
 */
public record Reply<T>(
    Outcome outcome,
    @Nullable String providerReference,
    @Nullable T result,
    List<String> reasonCodes,
    int attempts,
    @Nullable Duration retryAfter) {
  /** Keeps an unchangeable copy. */
  public Reply {
    reasonCodes = List.copyOf(reasonCodes);
  }

  /** The reply to a definite answer. */
  public static <T> Reply<T> of(Answer<T> answer, int attempts) {
    return new Reply<>(
        answer.declined() ? Outcome.DECLINED : Outcome.SUCCEEDED,
        answer.providerReference(),
        answer.result(),
        answer.reasonCodes(),
        attempts,
        null);
  }

  /** A reply without a result. */
  public static <T> Reply<T> without(
      Outcome outcome, String reasonCode, int attempts, @Nullable Duration retryAfter) {
    return new Reply<>(outcome, null, null, List.of(reasonCode), attempts, retryAfter);
  }
}
