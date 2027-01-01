package com.kbi.onboarding.domain;

import java.time.Duration;

/** When an unanswered command is sent again: 1, 2, 4 ... minutes, at most an hour (FR-006). */
public final class RetrySchedule {
  private static final long LONGEST = 3600;
  private static final long FIRST = 60;

  private RetrySchedule() {}

  /**
   * The wait before the next send.
   *
   * @param sent how often the command was sent, at least 1
   * @param spread a number from 0 to 1, so that many applications do not send together
   */
  public static Duration after(int sent, double spread) {
    long base = Math.min(LONGEST, FIRST << Math.min(10, Math.max(0, sent - 1)));
    // Between four fifths and the whole of the step, so that the cap is never passed.
    return Duration.ofMillis(Math.round(base * 1000 * (0.8 + 0.2 * spread)));
  }
}
