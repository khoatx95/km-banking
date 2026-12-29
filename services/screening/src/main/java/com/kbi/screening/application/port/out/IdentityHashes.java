package com.kbi.screening.application.port.out;

import java.util.UUID;

/** Which applications use which identity number, held as keyed hashes. */
public interface IdentityHashes {
  /** Makes screenings of one number wait for each other until the transaction ends. */
  void lock(String numberHash);

  /** Remembers the number of the application. */
  void record(UUID applicationId, String numberHash);

  /** How many other applications that are still open use the number. */
  long otherOpen(String numberHash, UUID applicationId);

  /** Applies a status of the application, unless a newer one was applied already. */
  void statusApplied(UUID applicationId, boolean closed, long sequence);
}
