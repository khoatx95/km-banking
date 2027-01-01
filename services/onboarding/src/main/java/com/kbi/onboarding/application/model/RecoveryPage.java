package com.kbi.onboarding.application.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of the applications in manual recovery, the longest waiting first. */
public record RecoveryPage(List<RecoveryEntry> items, @Nullable Position next) {
  /** Keeps an unchangeable copy of the items. */
  public RecoveryPage {
    items = List.copyOf(items);
  }
}
