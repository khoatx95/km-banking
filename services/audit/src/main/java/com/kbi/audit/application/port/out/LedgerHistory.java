package com.kbi.audit.application.port.out;

import com.kbi.audit.application.model.SearchCriteria;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.ChainedEntry;
import java.util.List;
import java.util.Optional;

/** Reading what the log holds. */
public interface LedgerHistory {
  /** The end of the removed periods, or the start of the chain. */
  ChainHead anchor();

  /** Up to {@code limit} entries above {@code position}, in order. */
  List<ChainedEntry> after(long position, int limit);

  /** The entry at a position. */
  Optional<ChainedEntry> at(long position);

  /** Matching entries, newest first. */
  List<ChainedEntry> search(SearchCriteria criteria);
}
