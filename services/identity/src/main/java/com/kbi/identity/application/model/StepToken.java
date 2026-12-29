package com.kbi.identity.application.model;

import java.time.Instant;

/** A step token of the customer and when it ends. */
public record StepToken(String token, Instant expiresAt) {
  /** Never prints the token. */
  @Override
  public String toString() {
    return "StepToken[expiresAt=" + expiresAt + "]";
  }
}
