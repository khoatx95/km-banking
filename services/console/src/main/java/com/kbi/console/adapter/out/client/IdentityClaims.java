package com.kbi.console.adapter.out.client;

import java.time.Instant;

/**
 * What a checked ID token says about a sign-in.
 *
 * @param subject the person in Keycloak
 * @param nonce what the token repeats of its sign-in
 * @param level the level of authentication; 2 has the second factor
 * @param authenticatedAt when the person gave their credentials
 * @param name the name shown on the pages
 */
public record IdentityClaims(
    String subject, String nonce, String level, Instant authenticatedAt, String name) {}
