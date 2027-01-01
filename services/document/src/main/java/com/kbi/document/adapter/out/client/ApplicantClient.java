package com.kbi.document.adapter.out.client;

import com.kbi.document.application.port.out.ApplicantGateway;
import com.kbi.document.domain.ConsentPurpose;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the consents and the name of an applicant from the application service. */
public class ApplicantClient implements ApplicantGateway {
  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to application. */
  public ApplicantClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Set<ConsentPurpose> consents(UUID applicationId) {
    JsonNode items;
    try {
      items = read(applicationId, "/consents?limit=100").path("items");
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.UNKNOWN) {
        return Set.of();
      }
      throw refused;
    } catch (JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
    Set<ConsentPurpose> found = EnumSet.noneOf(ConsentPurpose.class);
    for (JsonNode item : items) {
      String purpose = item.path("purpose").asString("");
      for (ConsentPurpose wanted : ConsentPurpose.values()) {
        if (wanted.name().equals(purpose)) {
          found.add(wanted);
        }
      }
    }
    return found;
  }

  @Override
  public Optional<String> fullName(UUID applicationId) {
    try {
      String name =
          read(applicationId, "/data").path("values").path("fullName").path("value").asString("");
      return name.isEmpty() ? Optional.empty() : Optional.of(name);
    } catch (RefusedException | JacksonException unavailable) {
      return Optional.empty();
    }
  }

  private JsonNode read(UUID applicationId, String rest) {
    return json.readTree(
        client.call(
            "GET",
            "/v1/applications/" + applicationId + rest,
            null,
            Map.of(),
            Map.of(404, Refusal.UNKNOWN)));
  }
}
