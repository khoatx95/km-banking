package com.kbi.identity.domain;

import static com.kbi.identity.domain.RecoveryStatus.CANCELLED;
import static com.kbi.identity.domain.RecoveryStatus.CHECKING;
import static com.kbi.identity.domain.RecoveryStatus.COMPLETED;
import static com.kbi.identity.domain.RecoveryStatus.EXPIRED;
import static com.kbi.identity.domain.RecoveryStatus.IN_REVIEW;
import static com.kbi.identity.domain.RecoveryStatus.REJECTED;
import static com.kbi.identity.domain.RecoveryStatus.STARTED;
import static com.kbi.identity.domain.RecoveryStatus.WAITING;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The transitions of PRD-005; any other combination of status and event has no effect. */
public final class RecoveryTable {
  private static final RecoveryTable TABLE = new RecoveryTable(rows());

  private final Map<RecoveryStatus, Map<RecoveryEvent, RecoveryStatus>> next;

  private RecoveryTable(List<Row> rows) {
    next = new EnumMap<>(RecoveryStatus.class);
    for (Row row : rows) {
      next.computeIfAbsent(row.from(), from -> new EnumMap<>(RecoveryEvent.class))
          .put(row.event(), row.to());
    }
  }

  private record Row(RecoveryStatus from, RecoveryEvent event, RecoveryStatus to) {}

  /** The status that the event leads to, if it has an effect in this status. */
  public static Optional<RecoveryStatus> next(RecoveryStatus from, RecoveryEvent event) {
    return Optional.ofNullable(TABLE.next.getOrDefault(from, Map.of()).get(event));
  }

  private static Row row(RecoveryStatus from, RecoveryEvent event, RecoveryStatus to) {
    return new Row(from, event, to);
  }

  private static List<Row> rows() {
    return List.of(
        row(STARTED, RecoveryEvent.EVIDENCE_SUBMITTED, CHECKING),
        row(STARTED, RecoveryEvent.START_EXPIRED, EXPIRED),
        row(STARTED, RecoveryEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(CHECKING, RecoveryEvent.CHECKS_PASSED, WAITING),
        row(CHECKING, RecoveryEvent.CHECKS_PASSED_WITH_EARLIER_CREDENTIAL, COMPLETED),
        row(CHECKING, RecoveryEvent.REVIEW_REQUIRED, IN_REVIEW),
        row(CHECKING, RecoveryEvent.CHECKS_FAILED, REJECTED),
        row(CHECKING, RecoveryEvent.RECAPTURE_REQUESTED, STARTED),
        row(CHECKING, RecoveryEvent.STEP_TIMED_OUT, STARTED),
        row(CHECKING, RecoveryEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(IN_REVIEW, RecoveryEvent.REVIEW_APPROVED, WAITING),
        row(IN_REVIEW, RecoveryEvent.REVIEW_APPROVED_WITH_EARLIER_CREDENTIAL, COMPLETED),
        row(IN_REVIEW, RecoveryEvent.OBJECTION_DISMISSED, COMPLETED),
        row(IN_REVIEW, RecoveryEvent.INFORMATION_REQUESTED, STARTED),
        row(IN_REVIEW, RecoveryEvent.REVIEW_REJECTED, REJECTED),
        row(IN_REVIEW, RecoveryEvent.CUSTOMER_CANCELLED, CANCELLED),
        row(WAITING, RecoveryEvent.WAIT_ENDED, COMPLETED),
        row(WAITING, RecoveryEvent.OBJECTION_RECEIVED, IN_REVIEW),
        row(WAITING, RecoveryEvent.CUSTOMER_CANCELLED, CANCELLED));
  }
}
