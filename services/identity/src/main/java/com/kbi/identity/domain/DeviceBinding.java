package com.kbi.identity.domain;

import java.util.UUID;

/**
 * The key in the device's secure hardware that the application is bound to (PRD-001 FR-017).
 *
 * @param applicationId the application
 * @param subjectId the customer
 * @param deviceKey the public key, as Base64 of its SubjectPublicKeyInfo
 * @param disabled whether no further step token is issued
 */
public record DeviceBinding(
    UUID applicationId, UUID subjectId, String deviceKey, boolean disabled) {
  /** Whether the request names the same customer and key. */
  public boolean matches(UUID subject, String key) {
    return subjectId.equals(subject) && deviceKey.equals(key);
  }
}
