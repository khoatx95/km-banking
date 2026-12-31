package com.kbi.audit.adapter.in.web;

import com.kbi.audit.application.model.HoldPage;
import com.kbi.audit.application.model.HoldPosition;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A page of requests; the cursor carries the position of its end. */
record HoldListResponse(List<HoldResponse> items, @Nullable String nextCursor) {
  /** The shape of a cursor: microseconds since 1970 and the request ID. */
  static final String CURSOR =
      "[0-9]{1,18}_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  static HoldListResponse of(HoldPage page) {
    HoldPosition next = page.next();
    return new HoldListResponse(
        page.items().stream().map(HoldResponse::of).toList(),
        next == null
            ? null
            : ChronoUnit.MICROS.between(Instant.EPOCH, next.requestedAt())
                + "_"
                + next.requestId());
  }

  static @Nullable HoldPosition position(@Nullable String cursor) {
    if (cursor == null) {
      return null;
    }
    int at = cursor.indexOf('_');
    return new HoldPosition(
        Instant.EPOCH.plus(Long.parseLong(cursor.substring(0, at)), ChronoUnit.MICROS),
        UUID.fromString(cursor.substring(at + 1)));
  }
}
