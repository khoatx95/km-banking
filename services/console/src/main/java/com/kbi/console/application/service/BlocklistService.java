package com.kbi.console.application.service;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.PendingImport;
import com.kbi.console.application.port.in.BlocklistUseCase;
import com.kbi.console.application.port.out.Blocklists;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The blocklist, with a token of the person that reaches screening only. */
public class BlocklistService implements BlocklistUseCase {
  private static final String AUDIENCE = "screening";

  private final SessionService sessions;
  private final Blocklists blocklists;

  /** Creates the service. */
  public BlocklistService(SessionService sessions, Blocklists blocklists) {
    this.sessions = sessions;
    this.blocklists = blocklists;
  }

  @Override
  public Page<PendingImport> waiting(String sessionId, @Nullable String cursor) {
    return blocklists.waiting(token(sessionId), cursor);
  }

  @Override
  public void propose(String sessionId, UUID importId, List<String> numbers) {
    blocklists.propose(token(sessionId), importId, numbers);
  }

  @Override
  public void approve(String sessionId, UUID importId, List<String> copy) {
    blocklists.approve(token(sessionId), importId, copy);
  }

  private String token(String sessionId) {
    return sessions.tokenFor(sessionId, AUDIENCE);
  }
}
