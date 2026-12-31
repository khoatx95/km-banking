package com.kbi.console.application.model;

import com.kbi.console.domain.Person;
import java.time.Instant;

/**
 * A stored session, without its tokens.
 *
 * @param person who it belongs to
 * @param formToken what every form of the session must carry
 * @param authenticatedAt when the person gave their credentials
 * @param lastSeenAt the last request
 */
public record Session(
    Person person, String formToken, Instant authenticatedAt, Instant lastSeenAt) {
  /** Never prints the form token. */
  @Override
  public String toString() {
    return "Session[redacted]";
  }
}
