package com.kbi.onboarding.application.port.out;

import java.util.UUID;

/** The erasure of the records of an application. */
public interface ApplicationRecords {
  /** Locks the application until the end of the transaction. */
  void lock(UUID applicationId);
}
