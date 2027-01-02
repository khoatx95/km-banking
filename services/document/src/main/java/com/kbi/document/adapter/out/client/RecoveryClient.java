package com.kbi.document.adapter.out.client;

import com.kbi.document.application.model.RecoveryView;
import com.kbi.document.application.port.out.RecoveryGateway;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads a recovery from the identity service. */
public class RecoveryClient implements RecoveryGateway {
  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to identity. */
  public RecoveryClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Optional<RecoveryView> find(UUID recoveryId) {
    try {
      JsonNode recovery =
          json.readTree(
              client.call(
                  "GET",
                  "/v1/recoveries/" + recoveryId,
                  null,
                  Map.of(),
                  Map.of(404, Refusal.UNKNOWN)));
      return Optional.of(
          new RecoveryView(
              UUID.fromString(recovery.path("applicationId").asString("")),
              recovery.path("status").asString(""),
              recovery.path("consentRecorded").asBoolean(false)));
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.UNKNOWN) {
        return Optional.empty();
      }
      throw refused;
    } catch (JacksonException | IllegalArgumentException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }
}
