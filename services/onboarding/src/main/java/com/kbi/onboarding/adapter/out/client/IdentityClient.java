package com.kbi.onboarding.adapter.out.client;

import com.kbi.onboarding.application.model.CodeSent;
import com.kbi.onboarding.application.port.out.IdentityGateway;
import com.kbi.onboarding.domain.Refusal;
import com.kbi.onboarding.domain.RefusedException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The identity service's API, as DEC-025 fixes it for the consumer and the provider. */
public class IdentityClient implements IdentityGateway {
  private static final String VERIFICATIONS = "/v1/phone-verifications";
  private static final String APPLICATIONS = "/v1/applications/";

  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the identity client. */
  public IdentityClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public CodeSent sendCode(String phoneNumber) {
    JsonNode answer =
        read(
            client.call(
                "POST",
                VERIFICATIONS,
                json.writeValueAsString(Map.of("phoneNumber", phoneNumber)),
                Map.of(),
                Map.of(429, Refusal.TOO_MANY_CODES)));
    try {
      return new CodeSent(
          UUID.fromString(answer.path("verificationId").asString("")),
          Instant.parse(answer.path("expiresAt").asString("")));
    } catch (IllegalArgumentException | DateTimeParseException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }

  @Override
  public void confirmCode(UUID verificationId, String code) {
    client.call(
        "POST",
        VERIFICATIONS + "/" + verificationId + "/attempts",
        json.writeValueAsString(Map.of("code", code)),
        Map.of(),
        Map.of(
            404, Refusal.PHONE_NOT_VERIFIED, 410, Refusal.CODE_EXPIRED, 422, Refusal.CODE_WRONG));
  }

  @Override
  public UUID subjectOf(UUID verificationId) {
    JsonNode answer =
        read(
            client.call(
                "GET",
                VERIFICATIONS + "/" + verificationId,
                null,
                Map.of(),
                Map.of(404, Refusal.PHONE_NOT_VERIFIED, 409, Refusal.PHONE_NOT_VERIFIED)));
    try {
      return UUID.fromString(answer.path("subjectId").asString(""));
    } catch (IllegalArgumentException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }

  @Override
  public void bindDevice(UUID applicationId, UUID subjectId, String deviceKey) {
    client.call(
        "PUT",
        APPLICATIONS + applicationId + "/device-binding",
        json.writeValueAsString(Map.of("subjectId", subjectId, "deviceKey", deviceKey)),
        Map.of(),
        Map.of(409, Refusal.DEVICE_CONFLICT));
  }

  @Override
  public String passkeyOptions(UUID applicationId) {
    String options =
        client.call(
            "POST", APPLICATIONS + applicationId + "/passkey-options", "{}", Map.of(), Map.of());
    // Only JSON is passed on to the caller.
    return json.writeValueAsString(read(options));
  }

  @Override
  public void registerPasskey(UUID applicationId, String credential) {
    client.call(
        "POST",
        APPLICATIONS + applicationId + "/passkeys",
        credential,
        Map.of(),
        Map.of(400, Refusal.PASSKEY_REFUSED, 422, Refusal.PASSKEY_REFUSED));
  }

  private JsonNode read(String body) {
    try {
      return json.readTree(body);
    } catch (tools.jackson.core.JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }
}
