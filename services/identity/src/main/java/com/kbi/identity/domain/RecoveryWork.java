package com.kbi.identity.domain;

import java.time.Duration;

/** The commands and timers of a recovery (PRD-005 FR-027, SAD-005 Retries). */
public final class RecoveryWork {
  /** How long a recovery waits for its evidence, and a submission for its checks. */
  public static final Duration STEP_LIMIT = Duration.ofHours(24);

  /** The wait before the new credentials work, from the first message that was accepted. */
  public static final Duration WAIT = Duration.ofHours(24);

  /** The period over which ended recoveries count towards review. */
  public static final Duration REPEAT_WINDOW = Duration.ofDays(30);

  /** Ended recoveries without completion that send the next one to review. */
  public static final int REPEATS = 3;

  private static final long FIRST_SECONDS = 60;

  private static final long LONGEST_SECONDS = 3600;

  private RecoveryWork() {}

  /** A command that is sent until it is answered. */
  public enum Step {
    OWNER_CHECK,
    EKYC_CHECK,
    REVIEW
  }

  /** A durable timer. */
  public enum TimerKind {
    START_EXPIRY,
    CHECK_LIMIT,
    REPLACEMENT
  }

  /**
   * How long after the given number of sends the command goes again: 1, 2, 4 ... then each hour.
   */
  public static Duration resendAfter(int sent) {
    long seconds = FIRST_SECONDS << Math.min(10, Math.max(0, sent - 1));
    return Duration.ofSeconds(Math.min(LONGEST_SECONDS, seconds));
  }
}
