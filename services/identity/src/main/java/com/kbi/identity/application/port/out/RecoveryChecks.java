package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.CheckResults;
import com.kbi.identity.domain.EkycOutcome;
import com.kbi.identity.domain.OwnerOutcome;
import java.util.UUID;

/** The results of each submission. */
public interface RecoveryChecks {
  /** Opens the results of a new submission. */
  void submitted(UUID recoveryId, long submission);

  /** The results of the newest submission. */
  CheckResults results(UUID recoveryId);

  /** Stores the answer about the SIM owner. */
  void ownerChecked(UUID recoveryId, OwnerOutcome outcome);

  /** Stores the result of the captures. */
  void ekycChecked(UUID recoveryId, EkycOutcome outcome, UUID checkId);
}
