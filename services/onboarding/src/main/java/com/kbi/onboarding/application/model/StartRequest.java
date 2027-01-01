package com.kbi.onboarding.application.model;

import java.util.UUID;

/**
 * The start of an application.
 *
 * @param verificationId the confirmed phone verification
 * @param deviceKey the public key of the device, Base64 of its SubjectPublicKeyInfo
 * @param replaceOpenApplication whether an open application on another device is cancelled
 * @param key the {@code Idempotency-Key}
 */
public record StartRequest(
    UUID verificationId, String deviceKey, boolean replaceOpenApplication, String key) {}
