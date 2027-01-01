package com.kbi.bff.domain;

/** Why the app is refused: by bff itself, or by the service that owns the step. */
public enum Refusal {
  /** A customer step came without a step token. */
  NO_STEP_TOKEN,
  /** A step before the step token came with a token. */
  TOKEN_NOT_TAKEN,
  /** The request cannot be read. */
  INVALID,
  /** The token was not accepted. */
  UNAUTHENTICATED,
  /** The caller may not do this. */
  FORBIDDEN,
  /** There is nothing at this address for the caller. */
  UNKNOWN,
  /** The step does not apply now. */
  CONFLICT,
  /** What the request refers to has expired. */
  GONE,
  /** The request is too large. */
  TOO_LARGE,
  /** The content type is not accepted. */
  UNSUPPORTED,
  /** The content is not accepted. */
  UNPROCESSABLE,
  /** The consent names a text that is not the current one. */
  TEXT_NOT_CURRENT,
  /** Too many attempts. */
  TOO_MANY,
  /** A service that the step needs cannot be used now. */
  UNAVAILABLE
}
