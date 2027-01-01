package com.kbi.console.application.port.out;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.PendingImport;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The blocklist of screening, called with the token of the person. */
public interface Blocklists {
  /** The proposals that wait for approval. */
  Page<PendingImport> waiting(String token, @Nullable String cursor);

  /** Proposes a whole list. */
  void propose(String token, UUID importId, List<String> numbers);

  /** Approves a proposal with a copy of its list. */
  void approve(String token, UUID importId, List<String> copy);
}
