package com.kbi.identity.adapter.out.client;

import com.kbi.identity.application.model.PendingCode;
import com.kbi.identity.application.model.Subscriber;
import com.kbi.identity.application.port.out.SimOwnerGateway;
import com.kbi.identity.application.port.out.SmsGateway;
import com.kbi.identity.domain.OwnerOutcome;
import com.kbi.identity.domain.RefusedException;
import com.kbi.identity.domain.VerificationPurpose;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The telco operations of the integration service (PRD-002). */
public class IntegrationClient implements SmsGateway, SimOwnerGateway {
  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the integration client. */
  public IntegrationClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public void sendCode(PendingCode code) {
    // A recovery code says what it is for, so that a customer who is asked for it is warned.
    String text =
        code.purpose() == VerificationPurpose.RECOVERY
            ? "Ma khoa hoac khoi phuc tai khoan KBI: "
                + code.code()
                + ". Het han sau 3 phut. Khong doc ma nay cho bat ky ai."
            : "Ma xac thuc KBI: " + code.code() + ". Het han sau 3 phut. Khong chia se ma nay.";
    // No application exists yet, so the verification stands in for it.
    post(
        "/v1/telco/sms",
        code.verificationId(),
        code.verificationId().toString(),
        Map.of("phoneNumber", code.phoneNumber(), "text", text));
  }

  @Override
  public OwnerOutcome check(UUID applicationId, String reference, Subscriber subscriber) {
    try {
      JsonNode answer =
          json.readTree(
              post(
                  "/v1/telco/sim-owner-checks",
                  applicationId,
                  reference,
                  Map.of(
                      "phoneNumber", subscriber.phoneNumber(),
                      "identityNumber", subscriber.identityNumber(),
                      "fullName", subscriber.fullName())));
      if (!"SUCCEEDED".equals(answer.path("outcome").asString(""))) {
        return OwnerOutcome.UNAVAILABLE;
      }
      // NOT_AVAILABLE: the operator does not know the owner.
      return switch (answer.path("result").asString("")) {
        case "MATCH" -> OwnerOutcome.MATCH;
        case "MISMATCH" -> OwnerOutcome.MISMATCH;
        default -> OwnerOutcome.UNAVAILABLE;
      };
    } catch (RefusedException unavailable) {
      return OwnerOutcome.UNAVAILABLE;
    }
  }

  private String post(String path, UUID applicationId, String reference, Map<String, String> data) {
    return client.callOnce(
        path,
        reference,
        numbered ->
            json.writeValueAsString(
                Map.of("applicationId", applicationId, "reference", numbered, "data", data)),
        Map.of());
  }
}
