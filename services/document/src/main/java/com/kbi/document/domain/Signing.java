package com.kbi.document.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One signing of the terms, as the answer to one command of onboarding.
 *
 * @param operationId the operation of integration that started it, which its result names
 * @param providerReference the reference of the provider, which the evidence is asked for with
 */
public record Signing(
    UUID applicationId,
    UUID commandId,
    String termsVersion,
    String termsDigest,
    SigningState state,
    UUID operationId,
    @Nullable String providerReference) {
  /** The same signing in another state. */
  public Signing in(SigningState next) {
    return new Signing(
        applicationId, commandId, termsVersion, termsDigest, next, operationId, providerReference);
  }
}
