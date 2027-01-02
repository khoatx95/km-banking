package com.kbi.identity.bootstrap;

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
 * @param security the issuer of the tokens of services and operators
 * @param services the services that identity calls
 * @param keys the secrets of hashes, columns and step tokens
 * @param passkey the relying party of the passkeys
 * @param stepAudiences the services that take a step token
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("identity")
@Validated
public record ServiceProperties(
    @NotNull @Valid Callers callers,
    @NotNull @Valid Security security,
    @NotNull @Valid Services services,
    @NotNull @Valid Keys keys,
    @NotNull @Valid RelyingParty passkey,
    @NotEmpty List<String> stepAudiences,
    @DefaultValue("identity_relay") String relaySlot,
    @NotNull @Valid Features features,
    @NotNull @Valid RecoverySettings recovery) {

  /** The client IDs that may call, by the part of the API (SAD-001 REST). */
  public record Callers(
      @NotEmpty List<String> onboarding,
      @NotEmpty List<String> bff,
      @NotEmpty List<String> ownerCheck,
      @NotEmpty List<String> contact,
      @NotEmpty List<String> recoveryRecord) {}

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
   * How identity calls the others.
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

  /**
   * The keys, each as Base64.
   *
   * @param hash 32 bytes for HMAC of numbers and codes
   * @param column 32 bytes for the encryption of columns, by key version
   * @param columnVersion the version that new values are written with
   * @param stepPrivate PKCS#8 private key on P-256
   * @param stepPublic its SubjectPublicKeyInfo
   */
  public record Keys(
      @NotBlank String hash,
      @NotEmpty Map<Integer, String> column,
      @Positive int columnVersion,
      @NotBlank String stepPrivate,
      @NotBlank String stepPublic) {
    /** Never prints a key. */
    @Override
    public String toString() {
      return "Keys[]";
    }
  }

  /** The domain of the passkeys and the origins the app answers from. */
  public record RelyingParty(@NotBlank String id, @NotEmpty List<String> origins) {}

  /** What is switched on; recovery is off until a release turns it on (PRD-005 Rollout). */
  public record Features(@DefaultValue("false") boolean recoveryEnabled) {}

  /** The setting for the first weeks after a launch. */
  public record RecoverySettings(@DefaultValue("false") boolean reviewEveryCase) {}
}
