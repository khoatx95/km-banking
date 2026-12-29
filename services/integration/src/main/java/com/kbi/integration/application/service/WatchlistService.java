package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.in.WatchlistUseCase;
import com.kbi.integration.application.port.out.WatchlistGateway;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Watchlists;

/** Watchlist searches. */
public class WatchlistService implements WatchlistUseCase {
  private final ProviderCalls calls;
  private final WatchlistGateway watchlist;

  /** Creates the service from its collaborators. */
  public WatchlistService(ProviderCalls calls, WatchlistGateway watchlist) {
    this.calls = calls;
    this.watchlist = watchlist;
  }

  @Override
  public Performed<Watchlists.Matches> search(CallerRequest request, Watchlists.Person person) {
    return calls.perform(
        Operation.SEARCH_WATCHLISTS, request, call -> watchlist.search(call, person));
  }
}
