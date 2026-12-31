package com.kbi.console.application.model;

import com.kbi.console.domain.Person;
import java.time.Instant;

/**
 * What Keycloak says about a completed sign-in.
 *
 * @param person who signed in
 * @param secondFactor whether the level of authentication of a second factor was reached
 * @param authenticatedAt when the person gave their credentials
 * @param tokens the tokens of the session
 */
public record SignedIn(
    Person person, boolean secondFactor, Instant authenticatedAt, Tokens tokens) {}
