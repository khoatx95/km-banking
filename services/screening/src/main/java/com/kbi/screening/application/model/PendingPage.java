package com.kbi.screening.application.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of the waiting imports; {@code next} is the version after which the next one starts. */
public record PendingPage(List<PendingImport> items, @Nullable Long next) {
  /** Keeps an unchangeable copy of the items. */
  public PendingPage {
    items = List.copyOf(items);
  }
}
