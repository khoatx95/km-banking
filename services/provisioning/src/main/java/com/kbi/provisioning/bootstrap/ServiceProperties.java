package com.kbi.provisioning.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the service. A missing or invalid value stops the start.
 *
 * @param security the issuer of the tokens of services and staff
 * @param services the services that provisioning calls
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("provisioning")
@Validated
public record ServiceProperties(
    @NotNull @Valid Security security,
    @NotNull @Valid Services services,
    @DefaultValue("provisioning_relay") String relaySlot,
    @DefaultValue("CURRENT_ACCOUNT") @Pattern(regexp = "[A-Z0-9_-]{1,30}") String product) {

  /**
   * Who issues the tokens of the callers.
   *
   * @param issuer the issuer
   * @param jwkSetUri where its keys are published
   * @param sslBundle the certificates that the keys are read with
   */
  public record Security(
      @NotBlank String issuer, @NotNull URI jwkSetUri, @Nullable String sslBundle) {}

  /**
   * How provisioning calls the others.
   *
   * @param tokenUri where it gets its tokens
   * @param clientId its client
   * @param clientSecret the secret of its client
   * @param application the application service
   * @param integration the integration service
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record Services(
      @NotNull URI tokenUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret,
      @NotNull URI application,
      @NotNull URI integration,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Services[clientId=" + clientId + "]";
    }
  }
}
