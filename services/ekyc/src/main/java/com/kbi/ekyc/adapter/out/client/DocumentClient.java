package com.kbi.ekyc.adapter.out.client;

import com.kbi.ekyc.application.model.CaptureFiles;
import com.kbi.ekyc.application.port.out.Captures;
import com.kbi.ekyc.domain.ChipData;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The captured files in the document service, each read with a one-time grant (PRD-001 FR-021). The
 * images are read by integration for the vendor; this service reads the chip data only.
 */
public class DocumentClient implements Captures {
  /** One grant for each attempt that integration makes at the vendor (PRD-002 providers). */
  private static final int VENDOR_ATTEMPTS = 2;

  private static final String PURPOSE = "ekyc-check";
  private static final Pattern DOCUMENT_NUMBER = Pattern.compile("[A-Z0-9]{6,20}");
  private static final Pattern IDENTITY_NUMBER = Pattern.compile("[0-9]{12}");
  private static final Pattern COUNTRY = Pattern.compile("[A-Z]{3}");
  private static final Pattern SEX = Pattern.compile("[FMX]");

  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to document. */
  public DocumentClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Optional<CaptureFiles> newest(UUID applicationId) {
    JsonNode items =
        answer(
                client.call(
                    "GET",
                    "/v1/applications/" + applicationId + "/files?limit=100",
                    null,
                    Map.of(),
                    Map.of()))
            .path("items");
    if (!items.isArray()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    Map<String, UUID> newest = new HashMap<>();
    // The list is newest first, so the first of a kind is the one that counts.
    for (JsonNode item : items) {
      newest.putIfAbsent(
          item.path("kind").asString(""), UUID.fromString(item.path("fileId").asString("")));
    }
    UUID front = newest.get("ID_FRONT");
    UUID back = newest.get("ID_BACK");
    UUID selfie = newest.get("SELFIE");
    UUID portrait = newest.get("PORTRAIT");
    UUID chip = newest.get("CHIP");
    if (front == null || back == null || selfie == null || portrait == null || chip == null) {
      return Optional.empty();
    }
    return Optional.of(new CaptureFiles(front, back, selfie, portrait, chip));
  }

  @Override
  public ChipData chip(UUID applicationId, UUID fileId) {
    String grant = grant(applicationId, fileId, "ekyc");
    String content =
        client.call("GET", "/v1/read-grants/" + grant + "/content", null, Map.of(), Map.of());
    try {
      return chipData(json.readTree(content));
    } catch (JacksonException | DateTimeParseException broken) {
      throw new RefusedException(Refusal.UNREADABLE, broken);
    }
  }

  @Override
  public List<String> vendorGrants(UUID applicationId, UUID fileId) {
    List<String> grants = new ArrayList<>();
    for (int attempt = 0; attempt < VENDOR_ATTEMPTS; attempt++) {
      grants.add(grant(applicationId, fileId, "integration"));
    }
    return grants;
  }

  private String grant(UUID applicationId, UUID fileId, String reader) {
    String body =
        json.writeValueAsString(
            Map.of(
                "applicationId",
                applicationId,
                "fileId",
                fileId,
                "reader",
                reader,
                "purpose",
                PURPOSE));
    String grant =
        answer(client.call("POST", "/v1/read-grants", body, Map.of(), Map.of()))
            .path("grant")
            .asString("");
    if (grant.isEmpty()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return grant;
  }

  private JsonNode answer(String body) {
    try {
      return json.readTree(body);
    } catch (JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }

  private static ChipData chipData(JsonNode chip) {
    return new ChipData(
        matching(chip, "documentNumber", DOCUMENT_NUMBER),
        matching(chip, "identityNumber", IDENTITY_NUMBER),
        text(chip, "fullName", 200),
        LocalDate.parse(text(chip, "dateOfBirth", 10)),
        matching(chip, "sex", SEX),
        matching(chip, "nationality", COUNTRY),
        text(chip, "permanentAddress", 400),
        LocalDate.parse(text(chip, "dateOfExpiry", 10)),
        text(chip, "securityObject", 100_000));
  }

  private static String text(JsonNode chip, String field, int longest) {
    String value = chip.path(field).asString("");
    if (value.isBlank() || value.length() > longest) {
      throw new RefusedException(Refusal.UNREADABLE);
    }
    return value;
  }

  private static String matching(JsonNode chip, String field, Pattern pattern) {
    String value = chip.path(field).asString("");
    if (!pattern.matcher(value).matches()) {
      throw new RefusedException(Refusal.UNREADABLE);
    }
    return value;
  }
}
