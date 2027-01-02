package com.kbi.ekyc.adapter.out.client;

import com.kbi.ekyc.application.port.out.CustomerData;
import com.kbi.ekyc.domain.ChipData;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The consents and the customer data in the application service. */
public class ApplicationClient implements CustomerData {
  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to application. */
  public ApplicationClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Optional<String> nationalIdConsent(UUID applicationId) {
    JsonNode items;
    try {
      items =
          json.readTree(
                  client.call(
                      "GET",
                      "/v1/applications/" + applicationId + "/consents?limit=100",
                      null,
                      Map.of(),
                      Map.of()))
              .path("items");
    } catch (JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
    if (!items.isArray()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    Optional<String> consent = Optional.empty();
    // Oldest first: the newest consent of the purpose is the one that is named.
    for (JsonNode item : items) {
      if ("NATIONAL_ID_DATA".equals(item.path("purpose").asString(""))) {
        consent = Optional.of(item.path("consentId").asString(""));
      }
    }
    return consent;
  }

  @Override
  public String identityNumber(UUID applicationId) {
    String number;
    try {
      number =
          json.readTree(
                  client.call(
                      "GET",
                      "/v1/applications/" + applicationId + "/data",
                      null,
                      Map.of(),
                      Map.of()))
              .path("values")
              .path("identityNumber")
              .path("value")
              .asString("");
    } catch (JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
    if (number.isEmpty()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return number;
  }

  @Override
  public void recordChip(UUID applicationId, UUID commandId, ChipData chip) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("fullName", chip.fullName());
    values.put("identityNumber", chip.identityNumber());
    values.put("dateOfBirth", chip.dateOfBirth().toString());
    values.put("sex", chip.sex());
    values.put("nationality", chip.nationality());
    values.put("permanentAddress", chip.permanentAddress());
    client.call(
        "POST",
        "/v1/applications/" + applicationId + "/data-versions",
        json.writeValueAsString(Map.of("source", "CHIP", "values", values)),
        // A command that is handled again writes no second version.
        Map.of("Idempotency-Key", "ekyc:" + commandId),
        Map.of());
  }
}
