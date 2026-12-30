package com.kbi.provisioning.application.port.in;

/** Deleting bookkeeping that is no longer needed. */
public interface CleanUpUseCase {
  /** Deletes old inbox and outbox rows. */
  void cleanUp();
}
