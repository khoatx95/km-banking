package com.kbi.notification.application.port.in;

import com.kbi.notification.application.model.Delivery;
import java.util.UUID;

/** Tells the customer about suspensions and recoveries (PRD-005 FR-024 to FR-026). */
public interface RecoveryUseCase {
  /** The credentials of the application were suspended. */
  void suspended(Delivery delivery);

  /** The recovery of the application has a new status. */
  void changed(Delivery delivery, UUID recoveryId, String status);

  /** Where push messages of the new device go once the recovery has completed. */
  void pushTarget(UUID recoveryId, String deviceToken);

  /** Tells each wait again that no channel has accepted for an hour. */
  void repeatUnreached();
}
