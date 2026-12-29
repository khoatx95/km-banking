package com.kbi.integration.domain;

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

  /** The possible matches. */
  public record Matches(List<Match> matches) {
    /** Keeps an unchangeable copy. */
    public Matches {
      matches = List.copyOf(matches);
    }
  }
}
