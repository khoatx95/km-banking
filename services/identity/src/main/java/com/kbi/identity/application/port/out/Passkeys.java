package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Passkey;
import java.util.Optional;
import java.util.UUID;

/** The passkeys of applicants. */
public interface Passkeys {
  /** Stores the passkey as inactive, replacing an inactive one of the application. */
  boolean store(UUID applicationId, Passkey passkey);

  /** Activates the passkey of the application; returns whether one became active. */
  boolean activate(UUID applicationId);

  /** Disables the passkey of the application. */
  void disable(UUID applicationId);

  /** The active passkey of the application. */
  Optional<Passkey> active(UUID applicationId);

  /**
   * Stores the signature counter of an authentication, unless the stored passkey is no longer the
   * one that was checked.
   *
   * @return whether it was stored
   */
  boolean counted(UUID applicationId, Passkey checked, long counter);
}
