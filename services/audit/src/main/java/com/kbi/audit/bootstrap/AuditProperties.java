package com.kbi.audit.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The settings of the service. A missing or invalid value stops the start.
 *
 * @param sources the services that publish audit events
 * @param holdServices the services that have to apply a legal hold
 * @param erasureServices the services that have to confirm an erasure
 */
@ConfigurationProperties("audit")
@Validated
public record AuditProperties(
    @NotEmpty List<String> sources,
    @DefaultValue List<String> holdServices,
    @DefaultValue List<String> erasureServices,
    @NotNull Path signatureDirectory,
    @NotNull @Valid KeyService keyService,
    @NotNull @Valid Retention retention,
    @NotNull @Valid Security security,
    @DefaultValue Features features,
    @DefaultValue("audit_relay") String relaySlot) {

  /** The software key service (DEC-020). */
  public record KeyService(
      @NotNull URI url,
      @NotBlank String roleId,
      @NotBlank String secretId,
      @DefaultValue("audit-signing") String keyName,
      @Nullable String sslBundle,
      @DefaultValue("2s") Duration connectTimeout,
      @DefaultValue("5s") Duration readTimeout) {}

  /** The role that may remove expired periods. */
  public record Retention(@NotBlank String username, @NotBlank String password) {}

  /** The token issuer. */
  public record Security(
      @NotBlank String issuer,
      @NotNull URI jwkSetUri,
      @DefaultValue("audit") String audience,
      @Nullable String sslBundle) {}

  /** Feature flags, off unless switched on (DEC-013 K11 Q13d). */
  public record Features(@DefaultValue("false") boolean searchEnabled) {}
}
