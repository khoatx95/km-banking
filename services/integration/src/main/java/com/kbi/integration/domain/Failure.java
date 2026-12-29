package com.kbi.integration.domain;

/** Why a provider gave no usable answer, and what follows from it (SAD-002 Failure Handling). */
public enum Failure {
  /** The connection could not be made: nothing was sent. */
  NOT_CONNECTED(true),
  TIMEOUT(true),
  CONNECTION_LOST(true),
  /** HTTP 429. */
  THROTTLED(true),
  /** HTTP 503. */
  SERVICE_UNAVAILABLE(true),
  /** HTTP 502 or 504. */
  GATEWAY(true),
  /** Another server error. */
  SERVER_ERROR(false),
  /** An answer that breaks the provider's contract. */
  CONTRACT_BROKEN(false),
  /** The provider refuses the credential, so the request had no effect. */
  REFUSED_CREDENTIAL(false),
  /** The provider refuses the request as wrong. */
  REJECTED(false),
  /** Watchlist data too old to answer from. */
  STALE_DATA(false);

  private final boolean passing;

  Failure(boolean passing) {
    this.passing = passing;
  }

  /** Whether another attempt may follow: only a passing fault of a repeatable operation. */
  public boolean retryable(boolean safeToRepeat) {
    return safeToRepeat && passing;
  }

  /** The outcome after the last attempt. */
  public Outcome outcome(boolean safeToRepeat) {
    return switch (this) {
      case REJECTED -> Outcome.INVALID_REQUEST;
      case NOT_CONNECTED, REFUSED_CREDENTIAL, STALE_DATA -> Outcome.UNAVAILABLE;
      // The provider may have acted.
      default -> safeToRepeat ? Outcome.UNAVAILABLE : Outcome.OUTCOME_UNKNOWN;
    };
  }

  /** Whether the failure says something about the health of the provider. */
  public boolean countsForBreaker() {
    return this != REJECTED;
  }
}
