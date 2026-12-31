package com.kbi.bff.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.Resource;
import org.springframework.validation.annotation.Validated;

/** The addresses, flags, limits and texts of bff (SAD-004). */
@Validated
@ConfigurationProperties("bff")
public record BffProperties(
    @NotNull @Valid Services services,
    @DefaultValue @Valid Features features,
    @DefaultValue @Valid Calls calls,
    @NotNull Resource consentTexts) {

  /**
   * The services that own the steps, and how bff gets its own tokens.
   *
   * @param onboarding the application and its workflow
   * @param identity challenges and step tokens
   * @param document files and terms
   * @param notification push messages
   * @param tokenUri the token endpoint
   * @param clientId the client of bff
   * @param clientSecret its secret
   * @param sslBundle the certificates that they are trusted with
   */
  public record Services(
      @NotNull URI onboarding,
      @NotNull URI identity,
      @NotNull URI document,
      @NotNull URI notification,
      @NotNull URI tokenUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Services[clientId=" + clientId + "]";
    }
  }

  /**
   * What can be switched off.
   *
   * @param journeyEnabled whether the app can use the API at all
   */
  public record Features(@DefaultValue("true") boolean journeyEnabled) {}

  /**
   * How the owners are called and how large a request may be.
   *
   * @param connectTimeout for a connection
   * @param stepTimeout for a step
   * @param fileTimeout for a file
   * @param jsonBytes the largest body of a step
   * @param fileBytes the largest file and what surrounds it
   * @param breakerWindow the calls a breaker looks at
   * @param breakerMinimum the calls before it may open
   * @param breakerFailureRate the percentage of failures that opens it
   * @param breakerOpen how long it stays open
   */
  public record Calls(
      @DefaultValue("2s") Duration connectTimeout,
      @DefaultValue("20s") Duration stepTimeout,
      @DefaultValue("60s") Duration fileTimeout,
      @DefaultValue("65536") @Positive long jsonBytes,
      @DefaultValue("10551296") @Positive long fileBytes,
      @DefaultValue("20") @Positive int breakerWindow,
      @DefaultValue("10") @Positive int breakerMinimum,
      @DefaultValue("50") @Positive float breakerFailureRate,
      @DefaultValue("10s") Duration breakerOpen) {}
}
