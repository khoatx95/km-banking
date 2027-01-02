package com.kbi.identity.application.model;

import org.jspecify.annotations.Nullable;

/** The proof of an earlier credential: a signature of the device key, or a passkey assertion. */
public record Proof(@Nullable String signature, @Nullable String assertion) {
  @Override
  public String toString() {
    return "Proof[]";
  }
}
