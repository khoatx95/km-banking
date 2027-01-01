package com.kbi.review.application.model;

import com.kbi.review.domain.ReviewCase;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One page of the queue; the cursor starts the next one. */
public record QueuePage(List<ReviewCase> items, @Nullable UUID nextCursor) {
  /** Keeps an unchangeable copy of the items. */
  public QueuePage {
    items = List.copyOf(items);
  }
}
