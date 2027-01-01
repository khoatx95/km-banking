package com.kbi.bff.domain;

import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/** A request that bff does not answer with success. Its text never comes from another service. */
public final class RefusedException extends RuntimeException {
  private static final long serialVersionUID = 1L;
  private static final long NO_WAIT = -1;

  private final Refusal refusal;
  private final String reason;
  private final long retryAfterSeconds;

  /** A refusal of bff itself. */
  public RefusedException(Refusal refusal) {
    this(refusal, refusal.name(), NO_WAIT);
  }

  /** A step that could not be reached. */
  public RefusedException(Refusal refusal, Throwable cause) {
    super(refusal.name(), cause);
    this.refusal = refusal;
    this.reason = refusal.name();
    this.retryAfterSeconds = NO_WAIT;
  }

  private RefusedException(Refusal refusal, String reason, long retryAfterSeconds) {
    super(refusal.name());
    this.refusal = refusal;
    this.reason = reason;
    this.retryAfterSeconds = retryAfterSeconds;
  }

  /** The refusal of an owner, with only its listed reason code. */
  public static RefusedException ofOwner(
      Refusal refusal, @Nullable String reason, OptionalLong retryAfterSeconds) {
    return new RefusedException(
        refusal, Reasons.neutral(reason), retryAfterSeconds.orElse(NO_WAIT));
  }

  /** Why. */
  public Refusal refusal() {
    return refusal;
  }

  /** The reason code for the app. */
  public String reason() {
    return reason;
  }

  /** How long to wait before the next attempt, if the owner said so. */
  public OptionalLong retryAfterSeconds() {
    return retryAfterSeconds < 0 ? OptionalLong.empty() : OptionalLong.of(retryAfterSeconds);
  }
}
