package com.kbi.identity.domain;

/**
 * The customer's only credential (PRD-001 FR-019). It is stored as inactive and works only after
 * the account exists.
 *
 * @param credentialId the identifier of the authenticator, Base64 for URLs
 * @param publicKey the attested credential data, Base64
 * @param signCount the signature counter at registration
 */
public record Passkey(String credentialId, String publicKey, long signCount) {}
