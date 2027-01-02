package com.kbi.console.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the console.
 *
 * @param sessions how long a session lasts
 * @param sessionKey the Base64 of 32 bytes that encrypt the tokens in the database
 * @param keycloak where staff sign in
 * @param services the called services
 * @param sslBundle the trust of the calls to Keycloak and the services, if not the platform's
 * @param calls the time limits and breakers of the calls
 */
@Validated
@ConfigurationProperties("console")
record ConsoleProperties(
    @Valid @NotNull Sessions sessions,
    @NotBlank String sessionKey,
    @Valid @NotNull Keycloak keycloak,
    @Valid @NotNull Services services,
    @Nullable String sslBundle,
    @DefaultValue Calls calls) {
  /** Never prints the key. */
  @Override
  public String toString() {
    return "ConsoleProperties[sessions=" + sessions + "]";
  }

  record Sessions(@DefaultValue("PT15M") Duration idle, @DefaultValue("PT8H") Duration total) {}

  record Keycloak(
      @NotBlank String issuer,
      @NotNull URI authorizationUri,
      @NotNull URI tokenUri,
      @NotNull URI logoutUri,
      @NotNull URI jwkSetUri,
      @NotNull URI redirectUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Keycloak[issuer=" + issuer + ", clientId=" + clientId + "]";
    }
  }

  record Services(
      @NotNull URI review,
      @NotNull URI onboarding,
      @NotNull URI audit,
      @NotNull URI screening,
      @NotNull URI identity) {}

  // Together they stay below the 20 s of a page, and with a blocklist file below its 60 s (SAD-004
  // Time limits).
  record Calls(
      @DefaultValue("PT2S") Duration connectTimeout,
      @DefaultValue("PT4S") Duration identityTimeout,
      @DefaultValue("PT10S") Duration serviceTimeout,
      @DefaultValue("PT50S") Duration fileTimeout,
      @DefaultValue("20") int breakerWindow,
      @DefaultValue("10") int breakerMinimum,
      @DefaultValue("50") float breakerFailureRate,
      @DefaultValue("PT10S") Duration breakerOpen) {}
}
