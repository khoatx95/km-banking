package com.kbi.integration.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the service. A missing or invalid value stops the start.
 *
 * @param security the issuer of the tokens
 * @param features the feature flags, {@code <adapter>-enabled}; a missing one is off
 * @param adapters the provider of each adapter
 * @param callback the keys of the provider callbacks
 * @param document where images are read
 * @param lanes changes to the limits of PRD-002, by operation
 * @param breaker when the circuit breakers open and close
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("integration")
@Validated
public record ServiceProperties(
    @NotNull @Valid Security security,
    @DefaultValue Map<String, Boolean> features,
    @DefaultValue Map<String, @Valid AdapterProperties> adapters,
    @DefaultValue @Valid Callback callback,
    @NotNull @Valid Document document,
    @DefaultValue Map<String, @Valid LaneProperties> lanes,
    @DefaultValue @Valid Breaker breaker,
    @DefaultValue("integration_relay") String relaySlot) {

  /** The token issuer. */
  public record Security(
      @NotBlank String issuer,
      @NotNull URI jwkSetUri,
      @DefaultValue("integration") String audience,
      @Nullable String sslBundle) {}

  /**
   * The provider of one adapter.
   *
   * @param provider {@code simulator}, or {@code smtp} for email
   * @param url where the provider's operations of this adapter are
   * @param credential the current credential
   * @param nextCredential the credential to use when the current one is refused
   * @param sslBundle the bundle of authorities that the provider's certificate is checked with
   * @param ratePerSecond the agreed request rate
   * @param sender the sender address, for email
   */
  public record AdapterProperties(
      @DefaultValue("simulator") String provider,
      @Nullable URI url,
      @Nullable String credential,
      @Nullable String nextCredential,
      @Nullable String sslBundle,
      @DefaultValue("50") @Positive int ratePerSecond,
      @DefaultValue("no-reply@kbi.example") String sender) {
    /** Never prints a credential. */
    @Override
    public String toString() {
      return "AdapterProperties[provider=" + provider + ", url=" + url + "]";
    }
  }

  /**
   * The keys of the provider callbacks.
   *
   * @param currentKey the key callbacks are signed with
   * @param nextKey the key that replaces it
   * @param ratePerSecond the most callbacks accepted each second
   */
  public record Callback(
      @Nullable String currentKey,
      @Nullable String nextKey,
      @DefaultValue("20") @Positive int ratePerSecond) {
    /** Never prints a key. */
    @Override
    public String toString() {
      return "Callback[ratePerSecond=" + ratePerSecond + "]";
    }
  }

  /**
   * The document service that holds the images, and the client this service authenticates with.
   *
   * @param url the address of the document service
   * @param tokenUrl the token endpoint of Keycloak
   * @param clientSecret the secret of the client {@code integration}
   */
  public record Document(
      @NotNull URI url,
      @NotNull URI tokenUrl,
      @DefaultValue("integration") String clientId,
      @Nullable String clientSecret,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Document[url=" + url + ", clientId=" + clientId + "]";
    }
  }

  /** A change to the limits of an operation; a missing value keeps the one of PRD-002. */
  public record LaneProperties(
      @Nullable Duration attemptLimit,
      @Nullable @Positive Integer attempts,
      @Nullable Duration totalLimit,
      @Nullable @Positive Integer concurrency) {}

  /** When the circuit breakers open and close. */
  public record Breaker(
      @DefaultValue("60s") Duration window,
      @DefaultValue("20") @Positive int minimumCalls,
      @DefaultValue("50") @Positive int failureRate,
      @DefaultValue("30s") Duration openFor,
      @DefaultValue("5") @Positive int trialCalls) {}
}
