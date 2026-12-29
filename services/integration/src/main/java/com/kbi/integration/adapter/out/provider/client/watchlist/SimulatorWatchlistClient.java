package com.kbi.integration.adapter.out.provider.client.watchlist;

import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.ProviderFailureException;
import com.kbi.integration.domain.Watchlists;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** The client of the simulated provider. */
public class SimulatorWatchlistClient implements WatchlistClient {
  /** Older list data gives no answer: an empty result would look like a clean one (FR-015). */
  private static final Duration OLDEST = Duration.ofHours(24);

  private final ProviderHttp http;
  private final Clock clock;

  /** Creates the client from the connection of its adapter. */
  public SimulatorWatchlistClient(ProviderHttp http, Clock clock) {
    this.http = http;
    this.clock = clock;
  }

  /** The provider's result, with the time of its list data. */
  record Found(Instant dataAsOf, List<Watchlists.Match> matches) {}

  @Override
  public Answer<Watchlists.Matches> search(ProviderCall call, Watchlists.Person person) {
    Answer<Found> found = http.post("search", call, person, Found.class);
    Found result = Objects.requireNonNull(found.result(), "result");
    if (result.dataAsOf() == null || result.matches() == null) {
      throw new ProviderFailureException(Failure.CONTRACT_BROKEN);
    }
    if (result.dataAsOf().isBefore(clock.instant().minus(OLDEST))) {
      throw new ProviderFailureException(Failure.STALE_DATA);
    }
    return new Answer<>(
        found.declined(),
        found.providerReference(),
        new Watchlists.Matches(result.dataAsOf(), result.matches()),
        found.reasonCodes());
  }
}
