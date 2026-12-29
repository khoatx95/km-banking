package com.kbi.identity.application.port.in;

import com.kbi.identity.application.model.Delivery;
import java.time.Instant;
import java.util.UUID;

/** What onboarding's events ask of this service (SAD-001 Commands and results). */
public interface CommandUseCase {
  /** Checks who the phone number is registered to and reports it. */
  void checkPhoneOwner(Delivery delivery, UUID commandId);

  /** Disables the passkey and the device and reports it. */
  void disableCredential(Delivery delivery, UUID commandId);

  /** Follows the status of an application; a completed one activates its passkey. */
  void statusChanged(Delivery delivery, String status, boolean decided, Instant at);
}
