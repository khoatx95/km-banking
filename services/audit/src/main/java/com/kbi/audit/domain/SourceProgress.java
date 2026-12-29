package com.kbi.audit.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * How far the audit sequence of one service has arrived (FR-020). {@code complete} is the highest
 * number up to which nothing is missing; {@code highest} is the highest number heard of, from an
 * event or a checkpoint.
 */
public record SourceProgress(
    String service,
    long complete,
    long highest,
    @Nullable Instant checkpointAt,
    @Nullable Instant missingSince) {

  /** Progress of a service that has not been heard from. */
  public static SourceProgress unheard(String service) {
    return new SourceProgress(service, 0, 0, null, null);
  }

  /** After events arrived; {@code waiting} holds the numbers above {@code complete} now present. */
  public SourceProgress received(long newestSequence, Set<Long> waiting) {
    long reached = complete;
    while (waiting.contains(reached + 1)) {
      reached++;
    }
    Instant since = reached > complete ? null : missingSince;
    return new SourceProgress(
        service, reached, Math.max(highest, newestSequence), checkpointAt, since);
  }

  /** After a checkpoint that says the service committed numbers up to {@code committed}. */
  public SourceProgress checkpoint(long committed, Instant at) {
    return new SourceProgress(service, complete, Math.max(highest, committed), at, missingSince);
  }

  /** Whether a number is missing. */
  public boolean incomplete() {
    return highest > complete;
  }

  /** Starts the waiting time of a gap when it is first seen. */
  public SourceProgress observedAt(Instant now) {
    Instant since = incomplete() ? (missingSince == null ? now : missingSince) : null;
    return new SourceProgress(service, complete, highest, checkpointAt, since);
  }

  /** Whether a number has been missing for longer than a late delivery takes. */
  public boolean lost(Instant now, Duration patience) {
    return incomplete() && missingSince != null && !now.isBefore(missingSince.plus(patience));
  }

  /** Whether nothing can be said about the service, because its checkpoints stopped. */
  public boolean silent(Instant now, Duration limit, Instant watchingSince) {
    Instant heard = checkpointAt == null ? watchingSince : checkpointAt;
    return now.isAfter(heard.plus(limit));
  }
}
