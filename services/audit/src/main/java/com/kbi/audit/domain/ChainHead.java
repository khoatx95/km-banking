package com.kbi.audit.domain;

import java.time.Instant;

/** The last position of the chain, or of a removed period, with its hash. */
public record ChainHead(long position, String hash, Instant recordedAt) {
  /** The head of an empty log. */
  public static final ChainHead GENESIS = new ChainHead(0, "0".repeat(64), Instant.EPOCH);
}
