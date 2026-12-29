package com.kbi.audit.application.model;

import com.kbi.audit.domain.ChainedEntry;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of a search, newest first, with the cursor of the next page. */
public record EntryPage(List<ChainedEntry> entries, @Nullable Long next) {
  /** Creates the entry page from its collaborators. */
  public EntryPage {
    entries = List.copyOf(entries);
  }
}
