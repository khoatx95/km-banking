package com.kbi.identity.adapter.out.client;

import com.kbi.identity.application.port.out.ConsentGateway;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.util.Map;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Records the consent to a recovery in application (SAD-005 REST between services). */
public class ApplicationConsentClient implements ConsentGateway {
  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates it from its collaborators. */
  public ApplicationConsentClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public UUID recoveryConsent(
      UUID applicationId, UUID recoveryId, String textVersion, String requestKey) {
    String answer =
        client.call(
            "POST",
            "/v1/applications/" + applicationId + "/recovery-consents",
            json.writeValueAsString(
                Map.of("recoveryId", recoveryId.toString(), "textVersion", textVersion)),
            Map.of("Idempotency-Key", requestKey),
            Map.of());
    try {
      return UUID.fromString(json.readTree(answer).path("consentId").asString(""));
    } catch (JacksonException | IllegalArgumentException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }
}
