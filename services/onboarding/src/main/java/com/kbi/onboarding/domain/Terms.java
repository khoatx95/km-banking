package com.kbi.onboarding.domain;

/** The terms the customer signs now: their version and the SHA-256 digest of their text. */
public record Terms(String version, String digest) {
  /** Refuses a value that is not a version and a digest. */
  public Terms {
    if (!version.matches("[A-Za-z0-9_.-]{1,40}") || !digest.matches("[0-9a-f]{64}")) {
      throw new IllegalArgumentException("the terms need a version and a SHA-256 digest");
    }
  }
}
