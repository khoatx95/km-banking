package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.Watchlists;

/** The watchlist data provider. Every call passes the limits of its adapter. */
public interface WatchlistGateway {
  /** Searches sanctions and politically exposed persons. */
  Reply<Watchlists.Matches> search(ProviderCall call, Watchlists.Person person);
}
