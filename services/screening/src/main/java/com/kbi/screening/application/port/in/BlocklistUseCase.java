package com.kbi.screening.application.port.in;

import com.kbi.screening.application.model.PendingPage;
import com.kbi.screening.domain.BlocklistImport;
import java.util.List;
import java.util.UUID;

/** The two-person import of the bank's blocklist. */
public interface BlocklistUseCase {
  /** Proposes the whole list; it is not in force before another person approves it. */
  BlocklistImport propose(String person, UUID importId, List<String> identityNumbers);

  /**
   * Puts a proposed list in force, if the approver's own copy holds the same numbers in any order
   * (PRD-004 FR-026). The copy is compared and not stored.
   */
  BlocklistImport approve(String person, UUID importId, List<String> copy);

  /** A page of the imports that wait for approval, the oldest first (PRD-004 FR-024). */
  PendingPage pending(long afterVersion, int limit);
}
