package com.kbi.notification.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the service. A missing or invalid value stops the start.
 *
 * @param security the issuer of the tokens of services and staff
 * @param services the services that notification calls
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("notification")
@Validated
public record ServiceProperties(
    @NotNull @Valid Security security,
    @NotNull @Valid Services services,
    @DefaultValue("notification_relay") String relaySlot) {

  /**
   * Who issues the tokens of the callers.
   *
   * @param keycloak the issuer of the tokens of staff
   * @param step the issuer of the step tokens of customers
   * @param sslBundle the certificates that the keys are read with
   */
  public record Security(
      @NotNull @Valid Issuer keycloak, @NotNull @Valid Issuer step, @Nullable String sslBundle) {}

  /** An issuer and where its keys are published. */
  public record Issuer(@NotBlank String issuer, @NotNull URI jwkSetUri) {}

  /**
   * How notification calls the others.
   *
   * @param tokenUri where it gets its tokens
   * @param clientId its client
   * @param clientSecret the secret of its client
   * @param identity the identity service
   * @param application the application service
   * @param integration the integration service
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record Services(
      @NotNull URI tokenUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret,
      @NotNull URI identity,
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
