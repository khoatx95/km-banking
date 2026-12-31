package com.kbi.console.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * When a session ends (PRD-004 FR-013, DEC-039 Q5): after a time without a request, or a time after
 * the authentication, whichever is first.
 *
 * @param idle the longest time without a request
 * @param total the longest time after the authentication
 */
public record SessionLimits(Duration idle, Duration total) {
  /** Refuses limits that end a session at once. */
  public SessionLimits {
    if (idle.isZero() || idle.isNegative() || total.isZero() || total.isNegative()) {
      throw new IllegalArgumentException("a session needs a positive time");
    }
  }

  /** Whether a session with these times has ended. */
  public boolean ended(Instant authenticatedAt, Instant lastSeenAt, Instant now) {
    return !now.isBefore(lastSeenAt.plus(idle)) || !now.isBefore(authenticatedAt.plus(total));
  }
}
