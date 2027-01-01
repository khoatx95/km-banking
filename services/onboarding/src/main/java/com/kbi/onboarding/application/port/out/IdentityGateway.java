package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.application.model.CodeSent;
import java.util.UUID;

/** The identity service: one-time passwords, device binding and passkeys. */
public interface IdentityGateway {
  /** Sends a one-time password. */
  CodeSent sendCode(String phoneNumber);

  /** Checks the password. */
  void confirmCode(UUID verificationId, String code);

  /** The holder of a confirmed phone verification: an opaque ID instead of the number. */
  UUID subjectOf(UUID verificationId);

  /** Binds the application to the device key; a repeat with the same key has no effect. */
  void bindDevice(UUID applicationId, UUID subjectId, String deviceKey);

  /** The options to create a passkey with, as the identity service gives them. */
  String passkeyOptions(UUID applicationId);

  /** Registers the created passkey; it stays inactive until the application is completed. */
  void registerPasskey(UUID applicationId, String credential);
}
