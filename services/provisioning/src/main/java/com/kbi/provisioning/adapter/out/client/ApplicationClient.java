package com.kbi.provisioning.adapter.out.client;

import com.kbi.provisioning.application.port.out.Applicants;
import com.kbi.provisioning.domain.Applicant;
import com.kbi.provisioning.domain.Refusal;
import com.kbi.provisioning.domain.RefusedException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the newest customer data from the application service. */
public class ApplicationClient implements Applicants {
  private final ServiceClient application;
  private final JsonMapper json;

  /** Creates the client. */
  public ApplicationClient(ServiceClient application, JsonMapper json) {
    this.application = application;
    this.json = json;
  }

  @Override
  public Applicant read(UUID applicationId) {
    String body =
        application.call(
            "GET",
            "/v1/applications/" + applicationId + "/data",
            null,
            Map.of(),
            Map.of(404, Refusal.UNKNOWN));
    JsonNode values = Answered.object(json, body).path("values");
    try {
      return new Applicant(
          value(values, "fullName"),
          LocalDate.parse(value(values, "dateOfBirth")),
          value(values, "identityNumber"),
          value(values, "permanentAddress"));
    } catch (DateTimeParseException broken) {
      throw new RefusedException(Refusal.UNREADABLE, broken);
    }
  }

  private static String value(JsonNode values, String field) {
    String found = values.path(field).path("value").asString("");
    if (found.isEmpty()) {
      throw new RefusedException(Refusal.UNREADABLE);
    }
    return found;
  }
}
