package com.kbi.document.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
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
 * @param security the issuers of the tokens
 * @param services the services that document calls
 * @param keyService the service that holds the wrapping key
 * @param store the object store of the files
 * @param terms the approved versions of the terms
 * @param readsAtOnce how many files may be open together
 * @param relaySlot the replication slot of the outbox relay
 */
@ConfigurationProperties("document")
@Validated
public record ServiceProperties(
    @NotNull @Valid Callers callers,
    @NotNull @Valid Security security,
    @NotNull @Valid Services services,
    @NotNull @Valid KeyServiceAccess keyService,
    @NotNull @Valid Store store,
    @NotNull Resource terms,
    @DefaultValue("10") @Min(1) int readsAtOnce,
    @DefaultValue("document_relay") String relaySlot) {

  /**
   * The client IDs of each use.
   *
   * @param readers who lists files and asks for grants
   * @param content who reads the content that a grant gives
   */
  public record Callers(@NotEmpty List<String> readers, @NotEmpty List<String> content) {}

  /**
   * Who issues the tokens of the callers.
   *
   * @param keycloak the issuer of the tokens of services and staff
   * @param step the issuer of the step tokens of customers
   * @param sslBundle the certificates that the keys are read with
   */
  public record Security(
      @NotNull @Valid Issuer keycloak, @NotNull @Valid Issuer step, @Nullable String sslBundle) {}

  /** An issuer and where its keys are published. */
  public record Issuer(@NotBlank String issuer, @NotNull URI jwkSetUri) {}

  /**
   * How document calls the others.
   *
   * @param tokenUri where it gets its tokens
   * @param clientId its client
   * @param clientSecret the secret of its client
   * @param application the application service
   * @param integration the integration service
   * @param identity the identity service
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record Services(
      @NotNull URI tokenUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret,
      @NotNull URI application,
      @NotNull URI integration,
      @NotNull URI identity,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Services[clientId=" + clientId + "]";
    }
  }

  /**
   * How the service uses the key service.
   *
   * @param url where it is
   * @param roleId the AppRole of the service
   * @param secretId the secret of the AppRole
   * @param keyName the wrapping key
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record KeyServiceAccess(
      @NotNull URI url,
      @NotBlank String roleId,
      @NotBlank String secretId,
      @NotBlank String keyName,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "KeyServiceAccess[roleId=" + roleId + "]";
    }
  }

  /**
   * The object store.
   *
   * @param endpoint where it is
   * @param bucket the bucket of the files
   * @param accessKey the only credential of the store
   * @param secretKey its secret
   * @param sslBundle the certificates of the calls, when they use TLS
   */
  public record Store(
      @NotNull URI endpoint,
      @NotBlank String bucket,
      @NotBlank String accessKey,
      @NotBlank String secretKey,
      @Nullable String sslBundle) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Store[endpoint=" + endpoint + ", bucket=" + bucket + "]";
    }
  }
}
