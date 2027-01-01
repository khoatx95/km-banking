package com.kbi.onboarding.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the service. A missing or invalid value stops the start.
 *
 * @param callers which services may call the operations without a customer's token
 * @param security the issuers of the tokens
 * @param services the services that onboarding calls
 * @param terms the terms and conditions that applicants sign
 * @param features what is switched on
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("onboarding")
@Validated
public record ServiceProperties(
    @NotNull @Valid Callers callers,
    @NotNull @Valid Security security,
    @NotNull @Valid Services services,
    @NotNull @Valid CurrentTerms terms,
    @NotNull @Valid Features features,
    @DefaultValue("onboarding_relay") String relaySlot) {

  /** The client IDs of the services that may call (SAD-001 REST). */
  public record Callers(@NotEmpty List<String> bff) {}

  /**
   * The token issuers: Keycloak for services and operators, identity for the customer.
   *
   * @param keycloak tokens of services and operators
   * @param step step tokens of the customer
   * @param sslBundle the certificates that their key sets are read with
   */
  public record Security(
      @NotNull @Valid Issuer keycloak, @NotNull @Valid Issuer step, @Nullable String sslBundle) {}

  /** One issuer of tokens and where its keys are published. */
  public record Issuer(@NotBlank String issuer, @NotNull URI jwkSetUri) {}

  /**
   * How onboarding calls the others.
   *
   * @param tokenUri where it gets its tokens
   * @param clientId its client
   * @param clientSecret the secret of its client
   * @param identity the identity service
   * @param application the application service
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record Services(
      @NotNull URI tokenUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret,
      @NotNull URI identity,
      @NotNull URI application,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Services[clientId=" + clientId + "]";
    }
  }

  /** The version and the SHA-256 of the terms. */
  public record CurrentTerms(@NotBlank String version, @NotBlank String digest) {}

  /**
   * Feature flags, off until a release turns them on.
   *
   * @param newApplicationsEnabled whether new applications are accepted
   * @param termsAcceptanceEnabled whether new applications ask to accept the terms before signing
   */
  public record Features(
      @DefaultValue("false") boolean newApplicationsEnabled,
      @DefaultValue("false") boolean termsAcceptanceEnabled) {}
}
