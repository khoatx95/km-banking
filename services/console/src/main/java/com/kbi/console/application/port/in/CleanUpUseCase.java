package com.kbi.console.application.port.in;

/** Removes what has ended. */
public interface CleanUpUseCase {
  /** Removes ended sessions and sign-ins. */
  void removeEnded();
}
