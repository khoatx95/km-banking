package com.kbi.audit.domain;

import java.time.Duration;
import java.time.Instant;

/** When the period of an application's records ends (PRD-003 Record periods, DEC-017 Q3). */
public final class Retention {
  /** After the account is closed, or after a decision that opened none. */
  public static final Duration AFTER_DECISION = Duration.ofDays(1827);

  /** After a draft that ended before any decision. */
  public static final Duration AFTER_DRAFT = Duration.ofDays(30);

  private Retention() {}

  /** The period of an application that reached {@code status}; an open account has no end yet. */
  public static java.util.Optional<Instant> endOf(String status, boolean decided, Instant at) {
    return switch (status) {
      case "REJECTED", "FAILED" -> java.util.Optional.of(at.plus(AFTER_DECISION));
      case "EXPIRED", "CANCELLED" ->
          java.util.Optional.of(at.plus(decided ? AFTER_DECISION : AFTER_DRAFT));
      default -> java.util.Optional.empty();
    };
  }
}
