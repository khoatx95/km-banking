package com.kbi.audit.application.port.in;

/** Removes message bookkeeping that is no longer needed (SAD-003 Tables in every service). */
public interface CleanUpUseCase {
  /** Removes what is past its keeping time. */
  void cleanUp();
}
