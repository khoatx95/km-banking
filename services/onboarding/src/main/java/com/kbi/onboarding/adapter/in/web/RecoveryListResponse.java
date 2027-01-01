package com.kbi.onboarding.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.onboarding.application.model.Position;
import com.kbi.onboarding.application.model.RecoveryEntry;
import com.kbi.onboarding.application.model.RecoveryPage;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A page of the applications in manual recovery; the cursor carries the position of its end. */
record RecoveryListResponse(List<Item> items, @Nullable String nextCursor) {
  /** The shape of a cursor: microseconds since 1970 and the application ID. */
  static final String CURSOR =
      "[0-9]{1,18}_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Item(UUID applicationId, Instant since, @Nullable String reasonCode) {
    static Item of(RecoveryEntry entry) {
      return new Item(entry.applicationId(), entry.since(), entry.reasonCode());
    }
  }

  static RecoveryListResponse of(RecoveryPage page) {
    Position next = page.next();
    return new RecoveryListResponse(
        page.items().stream().map(Item::of).toList(),
        next == null
            ? null
            : ChronoUnit.MICROS.between(Instant.EPOCH, next.since()) + "_" + next.applicationId());
  }

  static @Nullable Position position(@Nullable String cursor) {
    if (cursor == null) {
      return null;
    }
    int at = cursor.indexOf('_');
    return new Position(
        Instant.EPOCH.plus(Long.parseLong(cursor.substring(0, at)), ChronoUnit.MICROS),
        UUID.fromString(cursor.substring(at + 1)));
  }
}
