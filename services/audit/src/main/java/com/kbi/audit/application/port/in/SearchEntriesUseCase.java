package com.kbi.audit.application.port.in;

import com.kbi.audit.application.model.EntryPage;
import com.kbi.audit.application.model.SearchCriteria;

/** An auditor's search, itself audited (FR-021). */
public interface SearchEntriesUseCase {
  /** One page of matching entries, recorded as a search by this auditor. */
  EntryPage search(SearchCriteria criteria, String auditor);
}
