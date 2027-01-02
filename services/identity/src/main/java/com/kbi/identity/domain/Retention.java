package com.kbi.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/** When the period of an application's records ends (PRD-003 Record periods, DEC-017 Q3). */
public final class Retention {
  /** After the account is closed, or after a decision that opened none. */
  public static final Duration AFTER_DECISION = Duration.ofDays(1827);

  /** After a draft that ended before any decision. */
  public static final Duration AFTER_DRAFT = Duration.ofDays(30);

  /** How long an expired or cancelled recovery is kept (PRD-005 FR-029). */
  public static final Duration AFTER_UNFINISHED_RECOVERY = Duration.ofDays(30);

  private static final ZoneId BANK = ZoneId.of("Asia/Ho_Chi_Minh");

  private Retention() {}

  /** The period of an application that reached the status; an open account has no end yet. */
  public static Optional<Instant> endOf(String status, boolean decided, Instant at) {
    return switch (status) {
      case "REJECTED", "FAILED" -> Optional.of(at.plus(AFTER_DECISION));
      case "EXPIRED", "CANCELLED" -> Optional.of(at.plus(decided ? AFTER_DECISION : AFTER_DRAFT));
      default -> Optional.empty();
    };
  }

  /** The end of the period of an application whose account was closed on the day. */
  public static Instant endAfterClosing(LocalDate closedOn) {
    return closedOn.atStartOfDay(BANK).toInstant().plus(AFTER_DECISION);
  }
}
