package com.kbi.console.application.port.in;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.PendingImport;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The blocklist in a session (PRD-004 FR-023 to FR-025). The numbers are passed on, not kept. */
public interface BlocklistUseCase {
  /** The proposals that wait for approval. */
  Page<PendingImport> waiting(String sessionId, @Nullable String cursor);

  /** Proposes a whole list. */
  void propose(String sessionId, UUID importId, List<String> numbers);

  /** Approves a proposal with an own copy of its list. */
  void approve(String sessionId, UUID importId, List<String> copy);
}
