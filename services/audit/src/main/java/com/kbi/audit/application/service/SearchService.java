package com.kbi.audit.application.service;

import com.kbi.audit.application.model.EntryPage;
import com.kbi.audit.application.model.SearchCriteria;
import com.kbi.audit.application.port.in.SearchEntriesUseCase;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.ChainedEntry;
import java.util.List;

/** Searches the log and records that it was searched (FR-021). */
public class SearchService implements SearchEntriesUseCase {
  private final UnitOfWork unitOfWork;
  private final LedgerHistory history;
  private final Journal journal;

  /** Creates the search service from its collaborators. */
  public SearchService(UnitOfWork unitOfWork, LedgerHistory history, Journal journal) {
    this.unitOfWork = unitOfWork;
    this.history = history;
    this.journal = journal;
  }

  @Override
  public EntryPage search(SearchCriteria criteria, String auditor) {
    return unitOfWork.execute(() -> {
      List<ChainedEntry> found = history.search(criteria);
      boolean more = found.size() > criteria.limit();
      List<ChainedEntry> page = more ? found.subList(0, criteria.limit()) : found;
      journal.write(
          new AuditFact(auditor, "audit-searched", "COMPLETED", List.of(), null, null),
          criteria.applicationId());
      return new EntryPage(page, more ? page.getLast().position() : null);
    });
  }
}
