package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.NewCredential;
import com.kbi.identity.domain.Passkey;
import com.kbi.identity.domain.Recovery;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The new credential of an open recovery, apart from those in force, and the replaced ones. */
public interface RecoveryCredentials {
  /** Stores the device key of a new recovery. */
  void add(UUID recoveryId, String deviceKey);

  /** The new credential, as far as it is registered. */
  Optional<NewCredential> find(UUID recoveryId);

  /** Adds the new passkey. */
  void storePasskey(UUID recoveryId, Passkey passkey);

  /** Deletes the new device key and passkey. */
  void forget(UUID recoveryId);

  /** Whether the value is in force for any application or was ever replaced. */
  boolean taken(String deviceKeyOrCredentialId);

  /** Whether the value was replaced, so that it never becomes active again. */
  boolean revoked(String deviceKeyOrCredentialId);

  /** Records a replaced device key or passkey, which never works again (PRD-005 FR-020). */
  void revoke(String deviceKeyOrCredentialId, Recovery recovery, Instant at);

  /** Puts the new device key and passkey into the rows of the application. */
  void replace(UUID applicationId, String deviceKey, Passkey passkey);
}
