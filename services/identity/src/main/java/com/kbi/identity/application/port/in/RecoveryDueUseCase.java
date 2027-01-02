package com.kbi.identity.application.port.in;

/** What the passing of time does to the recoveries. */
public interface RecoveryDueUseCase {
  /** Fires due timers and sends due commands again. */
  int runDue();

  /** Asks the telecom operator for the due SIM owner checks. */
  int checkOwners();
}
