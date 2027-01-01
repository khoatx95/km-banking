package com.kbi.ekyc.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.Resource;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the service. A missing or invalid value stops the start.
 *
 * @param callers which services may call which operations
 * @param security the issuer of the tokens of services and staff
 * @param services the services that ekyc calls
 * @param policy the approved policy file
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("ekyc")
@Validated
public record ServiceProperties(
    @NotNull @Valid Callers callers,
    @NotNull @Valid Security security,
    @NotNull @Valid Services services,
    @NotNull Resource policy,
    @DefaultValue("ekyc_relay") String relaySlot) {

  /** The client IDs that may read the checks (SAD-001 REST). */
  public record Callers(@NotEmpty List<String> checks) {}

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
   * How ekyc calls the others.
   *
   * @param tokenUri where it gets its tokens
   * @param clientId its client
   * @param clientSecret the secret of its client
   * @param application the application service
   * @param document the document service
   * @param integration the integration service
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record Services(
      @NotNull URI tokenUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret,
      @NotNull URI application,
      @NotNull URI document,
      @NotNull URI integration,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Services[clientId=" + clientId + "]";
    }
  }
}
