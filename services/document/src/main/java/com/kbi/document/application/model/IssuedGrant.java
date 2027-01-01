package com.kbi.document.application.model;

import java.time.Instant;

/** A new grant: the secret is given out once and only its hash is kept. */
public record IssuedGrant(String grant, Instant expiresAt) {
  /** Never prints the secret. */
  @Override
  public String toString() {
    return "IssuedGrant[expiresAt=" + expiresAt + "]";
  }
}
