package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.OwnerCheck;
import com.kbi.identity.domain.SuspensionCause;
import java.util.UUID;

/** The results this service publishes. */
public interface Events {
  /** The result of the check of the number's owner. */
  void phoneOwnerChecked(UUID applicationId, OwnerCheck check);

  /** The passkey is disabled. */
  void credentialDisabled(UUID applicationId, UUID commandId);

  /** The customer or support suspended the credentials. */
  void credentialsSuspended(UUID applicationId, SuspensionCause cause);
}
