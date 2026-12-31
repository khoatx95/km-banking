package com.kbi.console.application.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One page of a list.
 *
 * @param <T> what is listed
 * @param items the entries
 * @param nextCursor where the next page starts, if there is one
 */
public record Page<T>(List<T> items, @Nullable String nextCursor) {
  /** Keeps an unchangeable copy of the entries. */
  public Page {
    items = List.copyOf(items);
  }
}
