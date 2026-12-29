package com.kbi.onboarding.domain;

import java.time.Duration;

/** A durable timer of an application with its length (PRD-001 FR-005). */
public enum TimerKind {
  /** A draft without activity. */
  DRAFT_EXPIRY(Duration.ofDays(30)),
  /** One automated check, or the creation of the account. */
  STEP_LIMIT(Duration.ofHours(24)),
  /** The signature of the customer. */
  SIGNING_LIMIT(Duration.ofDays(7));

  private final Duration length;

  TimerKind(Duration length) {
    this.length = length;
  }

  /** How long after its start the timer is due. */
  public Duration length() {
    return length;
  }
}
