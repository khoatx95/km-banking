package com.kbi.identity.domain;

import java.time.Duration;

/** The limits of one-time passwords (PRD-001 FR-016). */
public final class OtpPolicy {
  /** How long a code can be entered. */
  public static final Duration LIFETIME = Duration.ofMinutes(3);

  /** After this many wrong entries, the code is useless. */
  public static final int MAX_FAILURES = 5;

  /** At most this many codes go to one number in {@link #WINDOW}. */
  public static final int MAX_SENDS = 5;

  /** The time in which the sends are counted. */
  public static final Duration WINDOW = Duration.ofMinutes(60);

  /** How long a confirmed number can start an application (DEC-043). */
  public static final Duration PROOF_LIFETIME = Duration.ofMinutes(30);

  private OtpPolicy() {}
}
