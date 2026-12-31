package com.kbi.gateway.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The two windows of one client address (PRD-004 FR-003). */
public final class ClientWindows {
  private final SlidingWindow requests;
  private final Limit passwordLimit;
  private @Nullable SlidingWindow passwords;

  /** Creates the empty windows of a client. */
  public ClientWindows(Limit requestLimit, Limit passwordLimit) {
    this.requests = new SlidingWindow(requestLimit);
    this.passwordLimit = passwordLimit;
  }

  /**
   * Admits the request, or says how long the client has to wait. A refused request enters neither
   * window.
   *
   * @param now the time of the request
   * @param password whether the request asks for a one-time password
   * @return empty when admitted
   */
  public Optional<Duration> admit(Instant now, boolean password) {
    long millis = now.toEpochMilli();
    SlidingWindow asked = password ? passwordWindow() : null;
    long wait = Math.max(requests.untilRoom(millis), asked == null ? 0 : asked.untilRoom(millis));
    if (wait > 0) {
      return Optional.of(Duration.ofMillis(wait));
    }
    requests.add(millis);
    if (asked != null) {
      asked.add(millis);
    }
    return Optional.empty();
  }

  private SlidingWindow passwordWindow() {
    SlidingWindow window = passwords;
    if (window == null) {
      window = new SlidingWindow(passwordLimit);
      passwords = window;
    }
    return window;
  }
}
