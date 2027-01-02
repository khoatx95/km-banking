package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

record RecoveryProofBody(
    @NotNull UUID challengeId,
    @Nullable @Pattern(regexp = "[A-Za-z0-9+/]{40,200}={0,2}") String signature,
    @Nullable JsonNode assertion) {
  /** A device key or a passkey, and not both. */
  @AssertTrue
  boolean isOneProof() {
    return (signature == null) != (assertion == null);
  }

  @Override
  public String toString() {
    return "RecoveryProofBody[" + challengeId + "]";
  }
}
