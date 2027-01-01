package com.kbi.console.application.model;

import java.time.Instant;

/**
 * The tokens of one session at Keycloak.
 *
 * @param access the access token of the person
 * @param refresh renews it and ends the session at Keycloak
 * @param accessExpiresAt until when the access token holds
 */
public record Tokens(String access, String refresh, Instant accessExpiresAt) {
  /** Never prints a token. */
  @Override
  public String toString() {
    return "Tokens[redacted]";
  }
}
