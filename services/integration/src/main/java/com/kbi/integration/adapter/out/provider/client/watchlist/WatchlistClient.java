package com.kbi.integration.adapter.out.provider.client.watchlist;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Watchlists;

/** What a provider of this capability does; a failure is thrown. */
public interface WatchlistClient {
  /** Searches the lists. */
  Answer<Watchlists.Matches> search(ProviderCall call, Watchlists.Person person);
}
