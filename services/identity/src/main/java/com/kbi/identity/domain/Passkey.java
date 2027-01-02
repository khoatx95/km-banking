package com.kbi.identity.domain;

/**
 * The customer's only credential (PRD-001 FR-019). It is stored as inactive and works only after
 * the account exists.
 *
 * @param credentialId the identifier of the authenticator, Base64 for URLs
 * @param publicKey the attested credential data, Base64
 * @param signCount the signature counter at registration
 */
public record Passkey(String credentialId, String publicKey, long signCount) {
  /**
   * Whether the signature counter of an authentication shows no copy of the authenticator: it has
   * increased, or the authenticator keeps none and always says 0.
   */
  public boolean acceptsCounter(long next) {
    return next > signCount || (next == 0 && signCount == 0);
  }
}
