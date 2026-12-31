package com.kbi.console.application.model;

/**
 * What one sign-in keeps until Keycloak sends the person back.
 *
 * @param verifier the PKCE verifier
 * @param nonce what the ID token has to repeat
 */
public record SignInRequest(String verifier, String nonce) {
  /** Never prints either. */
  @Override
  public String toString() {
    return "SignInRequest[redacted]";
  }
}
