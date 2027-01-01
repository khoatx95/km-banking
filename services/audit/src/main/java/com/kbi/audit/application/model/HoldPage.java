package com.kbi.audit.application.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of the requests of a status, the oldest first. */
public record HoldPage(List<HoldView> items, @Nullable HoldPosition next) {
  /** Keeps an unchangeable copy of the items. */
  public HoldPage {
    items = List.copyOf(items);
  }
}
