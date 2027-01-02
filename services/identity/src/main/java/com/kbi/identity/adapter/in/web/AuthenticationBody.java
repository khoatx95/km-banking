package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * The challenge, the signature of the device key over its bytes and the authentication response of
 * the passkey as WebAuthn gives it.
 */
record AuthenticationBody(
    @NotNull UUID challengeId,
    @NotNull @Pattern(regexp = "[A-Za-z0-9+/]{40,200}={0,2}") String signature,
    @NotNull JsonNode assertion) {
  /** Never prints the signature or the assertion. */
  @Override
  public String toString() {
    return "AuthenticationBody[" + challengeId + "]";
  }
}
