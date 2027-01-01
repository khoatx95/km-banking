package com.kbi.application.application.port.out;

import java.util.UUID;

/** The one row each application has here, which orders the changes to it. */
public interface ApplicationRecords {
  /**
   * Locks the application until the end of the transaction, creating its row if it has none.
   *
   * @return whether its records have been erased
   */
  boolean lock(UUID applicationId);

  /** Whether the records have been erased, without locking. */
  boolean erased(UUID applicationId);
}
