package com.kbi.onboarding.domain;

import java.time.Instant;

/** A timer and when it is due. */
public record Timer(TimerKind kind, Instant dueAt) {
  /** The timer of the kind that starts now. */
  public static Timer from(TimerKind kind, Instant now) {
    return new Timer(kind, now.plus(kind.length()));
  }
}
