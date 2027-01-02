package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.RecoveryView;
import java.util.UUID;

/** Starting a recovery (PRD-005 FR-005 to FR-008). */
public interface RecoveryStartUseCase {
  /** Starts a recovery, or answers with the open one of the same device. */
  RecoveryView start(UUID verificationId, String requestKey, String deviceKey);
}
