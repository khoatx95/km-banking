package com.kbi.review.domain;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What a case about a recovery of credentials holds besides its reasons (PRD-005 FR-018).
 *
 * @param recoveryId the recovery
 * @param checkId the eKYC check of its captures
 * @param objection the objection; absent without one
 */
public record RecoveryReview(UUID recoveryId, UUID checkId, @Nullable Objection objection) {
  /**
   * Who objected and when.
   *
   * @param source the old device of the customer, or support for a caller
   * @param at when
   * @param duringWait whether the wait had started
   * @param staff who at support recorded it; absent for the device
   */
  public record Objection(Source source, Instant at, boolean duringWait, @Nullable String staff) {}

  /** Who an objection came from. */
  public enum Source {
    CUSTOMER,
    SUPPORT
  }
}
