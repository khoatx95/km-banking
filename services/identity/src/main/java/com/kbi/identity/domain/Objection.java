package com.kbi.identity.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An objection to a recovery (PRD-005 FR-017).
 *
 * @param source who objected
 * @param at when
 * @param duringWait whether the 24 hours of wait had started
 * @param staff who at support recorded it, for an objection of a caller
 */
public record Objection(Source source, Instant at, boolean duringWait, @Nullable String staff) {
  /** Where an objection came from. */
  public enum Source {
    CUSTOMER,
    SUPPORT
  }
}
