package com.kbi.gateway.domain;

import java.time.Duration;

/** At most {@code count} requests within {@code window}. */
public record Limit(int count, Duration window) {
  /** Refuses a limit that admits nothing. */
  public Limit {
    if (count < 1 || window.isZero() || window.isNegative()) {
      throw new IllegalArgumentException("a limit needs a positive number and time");
    }
  }
}
