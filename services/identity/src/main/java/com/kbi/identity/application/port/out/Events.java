package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.OwnerCheck;
import java.util.UUID;

/** The results this service publishes. */
public interface Events {
  /** The result of the check of the number's owner. */
  void phoneOwnerChecked(UUID applicationId, OwnerCheck check);

  /** The passkey is disabled. */
  void credentialDisabled(UUID applicationId, UUID commandId);
}
