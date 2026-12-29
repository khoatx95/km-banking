package com.kbi.application.application.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One page of a collection.
 *
 * @param items the records of the page
 * @param nextCursor where the next page starts, or nothing after the last page
 * @param <T> the kind of record
 */
public record Page<T>(List<T> items, @Nullable String nextCursor) {
  /** Keeps an unchangeable copy of the items. */
  public Page {
    items = List.copyOf(items);
  }
}
