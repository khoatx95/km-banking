package com.kbi.screening.application.port.in;

import com.kbi.screening.domain.BlocklistImport;
import java.util.List;
import java.util.UUID;

/** The two-person import of the bank's blocklist. */
public interface BlocklistUseCase {
  /** Proposes the whole list; it is not in force before another person approves it. */
  BlocklistImport propose(String person, UUID importId, List<String> identityNumbers);

  /** Puts a proposed list in force. */
  BlocklistImport approve(String person, UUID importId);
}
