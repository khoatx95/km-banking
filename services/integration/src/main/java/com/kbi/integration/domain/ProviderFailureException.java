package com.kbi.integration.domain;

import java.time.Duration;
import org.jspecify.annotations.Nullable;

/** A provider gave no usable answer. The message never repeats what was sent or received. */
public class ProviderFailureException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  private final Failure failure;
  private final transient @Nullable Duration retryAfter;

  /** Creates the failure of one attempt. */
  public ProviderFailureException(Failure failure) {
    this(failure, (Duration) null);
  }

  /** Creates the failure of one attempt from what caused it. */
  public ProviderFailureException(Failure failure, Throwable cause) {
    this(failure, (Duration) null);
    initCause(cause);
  }

  /** Creates the failure of one attempt, with the wait that the provider asked for. */
  public ProviderFailureException(Failure failure, @Nullable Duration retryAfter) {
    super("the provider call failed: " + failure);
    this.failure = failure;
    this.retryAfter = retryAfter;
  }

  /** Why the attempt failed. */
  public Failure failure() {
    return failure;
  }

  /** The wait that the provider asked for, if it did. */
  public @Nullable Duration retryAfter() {
    return retryAfter;
  }
}
