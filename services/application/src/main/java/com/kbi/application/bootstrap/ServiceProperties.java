package com.kbi.application.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the service. A missing or invalid value stops the start.
 *
 * @param callers which services may call which operations
 * @param security the issuer of the tokens
 * @param encryption the keys of the encrypted columns
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("application")
@Validated
public record ServiceProperties(
    @NotNull @Valid Callers callers,
    @NotNull @Valid Security security,
    @NotNull @Valid Encryption encryption,
    @DefaultValue("application_relay") String relaySlot) {

  /** The client IDs of the services that may call (SAD-001 REST). */
  public record Callers(
      @NotEmpty List<String> consentWriters,
      @NotEmpty List<String> readers,
      @NotEmpty List<String> historyReaders,
      @NotEmpty List<String> chipWriters,
      @NotEmpty List<String> customerWriters,
      @NotEmpty List<String> recoveryConsentWriters) {}

  /** The token issuer. */
  public record Security(
      @NotBlank String issuer,
      @NotNull URI jwkSetUri,
      @DefaultValue("application") String audience,
      @Nullable String sslBundle) {}

  /**
   * The keys of the column encryption.
   *
   * @param keys each key version that stored values may use, as Base64 of 256 bits
   * @param activeVersion the version new values are written with
   * @param fingerprintKey the key of request digests, as Base64 of 256 bits
   */
  public record Encryption(
      @NotEmpty Map<Integer, @NotBlank String> keys,
      @Positive int activeVersion,
      @NotBlank String fingerprintKey) {
    /** Never prints the keys. */
    @Override
    public String toString() {
      return "Encryption[activeVersion=" + activeVersion + "]";
    }
  }
}
