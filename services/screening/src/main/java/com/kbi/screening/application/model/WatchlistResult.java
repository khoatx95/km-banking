package com.kbi.screening.application.model;

import com.kbi.screening.domain.PossibleMatch;
import java.time.Instant;
import java.util.List;

/** What the watchlist provider found, and the date of the data it searched. */
public record WatchlistResult(Instant dataAsOf, List<PossibleMatch> matches) {
  /** Keeps an unchangeable copy. */
  public WatchlistResult {
    matches = List.copyOf(matches);
  }
}
