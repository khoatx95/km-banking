package com.kbi.integration.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** The data of the watchlist capability. */
public final class Watchlists {
  private Watchlists() {}

  /** Whom to search for. */
  public record Person(String fullName, @Nullable LocalDate dateOfBirth, String nationality) {}

  /** A possible match. */
  public record Match(String list, String listVersion, double score, String topic) {
    /** An answer without one of these is broken. */
    public Match {
      Objects.requireNonNull(list, "list");
      Objects.requireNonNull(listVersion, "listVersion");
      Objects.requireNonNull(topic, "topic");
    }
  }

  /**
   * The possible matches, and the date of the list data that was searched. A clear result has no
   * match to name a list version, so the date stands for it (PRD-001 FR-026).
   */
  public record Matches(Instant dataAsOf, List<Match> matches) {
    /** Keeps an unchangeable copy; an answer without the date is broken. */
    public Matches {
      Objects.requireNonNull(dataAsOf, "dataAsOf");
      matches = List.copyOf(matches);
    }
  }
}
