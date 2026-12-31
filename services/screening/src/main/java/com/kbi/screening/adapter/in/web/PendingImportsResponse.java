package com.kbi.screening.adapter.in.web;

import com.kbi.screening.application.model.PendingImport;
import com.kbi.screening.application.model.PendingPage;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A page of the waiting imports, as numbers of entries only. */
record PendingImportsResponse(List<Item> items, @Nullable String nextCursor) {
  /** One waiting import. */
  record Item(
      UUID importId,
      String proposedBy,
      Instant proposedAt,
      long entries,
      long additions,
      long removals) {
    static Item of(PendingImport pending) {
      return new Item(
          pending.importId(),
          pending.proposedBy(),
          pending.proposedAt(),
          pending.entries(),
          pending.additions(),
          pending.removals());
    }
  }

  static PendingImportsResponse of(PendingPage page) {
    Long next = page.next();
    return new PendingImportsResponse(
        page.items().stream().map(Item::of).toList(), next == null ? null : next.toString());
  }
}
