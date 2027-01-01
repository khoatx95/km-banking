package com.kbi.application.application.service;

import com.kbi.application.application.model.InvalidCursorException;
import com.kbi.application.application.model.Page;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Cursors of the paged collections: the reference of the last record of a page. */
final class Cursors {
  private Cursors() {}

  static UUID id(String cursor) {
    try {
      return UUID.fromString(cursor);
    } catch (IllegalArgumentException unreadable) {
      throw new InvalidCursorException(unreadable);
    }
  }

  static int number(String cursor) {
    try {
      return Integer.parseUnsignedInt(cursor);
    } catch (NumberFormatException unreadable) {
      throw new InvalidCursorException(unreadable);
    }
  }

  /** A page of the first {@code limit} of the records; one more than that means there is a next. */
  static <T> Page<T> page(List<T> found, int limit, Function<T, String> cursor) {
    if (found.size() <= limit) {
      return new Page<>(found, null);
    }
    List<T> items = found.subList(0, limit);
    return new Page<>(items, cursor.apply(items.get(limit - 1)));
  }
}
