package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Passkey;
import java.util.UUID;

/** The passkeys of applicants. */
public interface Passkeys {
  /** Stores the passkey as inactive, replacing an inactive one of the application. */
  boolean store(UUID applicationId, Passkey passkey);

  /** Activates the passkey of the application; returns whether one became active. */
  boolean activate(UUID applicationId);

  /** Disables the passkey of the application. */
  void disable(UUID applicationId);
}
