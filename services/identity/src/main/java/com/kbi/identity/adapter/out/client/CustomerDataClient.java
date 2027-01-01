package com.kbi.identity.adapter.out.client;

import com.kbi.identity.application.model.Identity;
import com.kbi.identity.application.port.out.CustomerDataGateway;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the identity the applicant gave from the application service. */
public class CustomerDataClient implements CustomerDataGateway {
  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the customer data client. */
  public CustomerDataClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Optional<Identity> identity(UUID applicationId) {
    JsonNode values =
        json.readTree(
                client.call(
                    "GET", "/v1/applications/" + applicationId + "/data", null, Map.of(), Map.of()))
            .path("values");
    String number = values.path("identityNumber").path("value").asString("");
    String name = values.path("fullName").path("value").asString("");
    return number.isEmpty() || name.isEmpty()
        ? Optional.empty()
        : Optional.of(new Identity(number, name));
  }
}
