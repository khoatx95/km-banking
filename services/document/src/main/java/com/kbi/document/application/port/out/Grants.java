package com.kbi.document.application.port.out;

import com.kbi.document.domain.ReadGrant;
import java.time.Instant;
import java.util.Optional;

/** The grants, kept as the hash of their secret. */
public interface Grants {
  /** Keeps the grant under the hash of its secret. */
  void add(String hash, ReadGrant grant);

  /**
   * Uses up the grant. Empty when no grant has the hash, it names another reader, it was used or it
   * has expired.
   */
  Optional<ReadGrant> use(String hash, String reader, Instant now);
}
