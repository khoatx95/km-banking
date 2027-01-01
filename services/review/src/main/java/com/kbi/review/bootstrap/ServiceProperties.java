package com.kbi.review.bootstrap;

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
 * @param services the services that review calls
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("review")
@Validated
public record ServiceProperties(
    @NotNull @Valid Security security,
    @NotNull @Valid Services services,
    @DefaultValue("review_relay") String relaySlot) {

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
   * How review calls the others.
   *
   * @param tokenUri where it gets its tokens
   * @param clientId its client
   * @param clientSecret the secret of its client
   * @param risk the risk service
   * @param ekyc the ekyc service
   * @param screening the screening service
   * @param document the document service
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record Services(
      @NotNull URI tokenUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret,
      @NotNull URI risk,
      @NotNull URI ekyc,
      @NotNull URI screening,
      @NotNull URI document,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Services[clientId=" + clientId + "]";
    }
  }
}
