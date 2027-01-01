package com.kbi.notification.adapter.out.client;

import com.kbi.notification.application.port.out.Contacts;
import com.kbi.notification.domain.Refusal;
import com.kbi.notification.domain.RefusedException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the number from identity and the email address from application. */
public class ContactClient implements Contacts {
  private static final Map<Integer, Refusal> REFUSALS = Map.of(404, Refusal.UNKNOWN);

  private final ServiceClient identity;
  private final ServiceClient application;
  private final JsonMapper json;

  /** Creates the client from the two services. */
  public ContactClient(ServiceClient identity, ServiceClient application, JsonMapper json) {
    this.identity = identity;
    this.application = application;
    this.json = json;
  }

  @Override
  public Optional<String> phone(UUID applicationId) {
    return read(identity, "/v1/applications/" + applicationId + "/contact")
        .flatMap(body -> text(body.get("phoneNumber")));
  }

  @Override
  public Optional<String> email(UUID applicationId) {
    return read(application, "/v1/applications/" + applicationId + "/data")
        .flatMap(body -> text(body.path("values").path("email").get("value")));
  }

  /** The answer, or nothing when the service holds nothing about the application. */
  private Optional<JsonNode> read(ServiceClient service, String path) {
    try {
      return Optional.of(json.readTree(service.call("GET", path, null, Map.of(), REFUSALS)));
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.UNKNOWN) {
        return Optional.empty();
      }
      throw refused;
    }
  }

  private static Optional<String> text(JsonNode value) {
    return value == null || !value.isString() || value.asString().isBlank()
        ? Optional.empty()
        : Optional.of(value.asString());
  }
}
