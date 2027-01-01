package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Watchlists;

/** Watchlist searches. */
public interface WatchlistUseCase {
  /** Searches the lists. */
  Performed<Watchlists.Matches> search(CallerRequest request, Watchlists.Person person);
}
