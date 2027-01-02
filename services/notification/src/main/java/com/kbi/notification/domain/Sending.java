package com.kbi.notification.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** When each channel is tried and whether a try is repeated (PRD-001 FR-038, DEC-034). */
public final class Sending {
  /** An SMS follows when the app did not confirm the push message within this time. */
  public static final Duration SMS_AFTER = Duration.ofMinutes(5);

  /** The most tries of one channel. */
  public static final int MAX_TRIES = 3;

  /** The pause before the next try. */
  public static final Duration PAUSE = Duration.ofMinutes(1);

  /** How long a try that started keeps others away, above every time limit of a call. */
  public static final Duration HOLD = Duration.ofMinutes(2);

  private Sending() {}

  /** When the first try of the channel is due for a message of the kind created then. */
  public static Instant firstDue(Channel channel, MessageKind kind, Instant createdAt) {
    return channel == Channel.SMS && !kind.security() ? createdAt.plus(SMS_AFTER) : createdAt;
  }

  /**
   * When to try again after the result, or nothing when the channel is finished. A push message may
   * be repeated at any time; an SMS or an email only when the provider did not get it, because
   * integration answers a repeated reference with the stored outcome.
   */
  public static Optional<Instant> again(Channel channel, SendResult result, int tries, Instant at) {
    boolean repeatable =
        result == SendResult.UNAVAILABLE
            || (channel == Channel.PUSH && result == SendResult.UNKNOWN_OUTCOME);
    return repeatable && tries < MAX_TRIES ? Optional.of(at.plus(PAUSE)) : Optional.empty();
  }
}
