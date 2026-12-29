package com.kbi.onboarding.application.model;

import java.util.UUID;

/**
 * A step that carries an idempotency key.
 *
 * @param applicationId the application
 * @param key the {@code Idempotency-Key} of the request
 * @param content everything the request says, from which its digest is taken
 */
public record StepRequest(UUID applicationId, String key, String content) {
  /** Never prints the content, which may hold customer data. */
  @Override
  public String toString() {
    return "StepRequest[applicationId=" + applicationId + "]";
  }
}
