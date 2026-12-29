package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.watchlist.WatchlistClient;
import com.kbi.integration.application.port.out.WatchlistGateway;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.Watchlists;

/** The watchlist client within its lanes. */
public class LanedWatchlist implements WatchlistGateway {
  private final Lanes lanes;
  private final WatchlistClient client;

  /** Creates the gateway from its collaborators. */
  public LanedWatchlist(Lanes lanes, WatchlistClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Watchlists.Matches> search(ProviderCall call, Watchlists.Person person) {
    return lanes.run(Operation.SEARCH_WATCHLISTS, attempt -> client.search(call, person));
  }
}
