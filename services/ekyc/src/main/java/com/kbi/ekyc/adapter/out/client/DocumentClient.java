package com.kbi.ekyc.adapter.out.client;

import com.kbi.ekyc.application.model.CaptureFiles;
import com.kbi.ekyc.application.model.RecoveryCaptures;
import com.kbi.ekyc.application.port.out.Captures;
import com.kbi.ekyc.domain.ChipFile;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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

  private final ServiceClient client;
  private final JsonMapper json;
  private final ChipFileReader files;

  /** Creates the client from the connection to document. */
  public DocumentClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
    this.files = new ChipFileReader(json);
  }

  @Override
  public Optional<CaptureFiles> newest(UUID applicationId) {
    Map<String, JsonNode> newest = newestOfEachKind("/v1/applications/" + applicationId);
    JsonNode front = newest.get("ID_FRONT");
    JsonNode back = newest.get("ID_BACK");
    JsonNode selfie = newest.get("SELFIE");
    JsonNode portrait = newest.get("PORTRAIT");
    JsonNode chip = newest.get("CHIP");
    if (front == null || back == null || selfie == null || portrait == null || chip == null) {
      return Optional.empty();
    }
    return Optional.of(
        new CaptureFiles(
            fileId(front),
            fileId(back),
            fileId(selfie),
            fileId(portrait),
            fileId(chip),
            portrait.path("sha256").asString("")));
  }

  @Override
  public Optional<RecoveryCaptures> ofRecovery(UUID recoveryId) {
    Map<String, JsonNode> newest = newestOfEachKind("/v1/recoveries/" + recoveryId);
    JsonNode selfie = newest.get("SELFIE");
    JsonNode portrait = newest.get("PORTRAIT");
    JsonNode chip = newest.get("CHIP");
    if (selfie == null || portrait == null || chip == null) {
      return Optional.empty();
    }
    return Optional.of(
        new RecoveryCaptures(
            fileId(selfie), fileId(portrait), fileId(chip), portrait.path("sha256").asString("")));
  }

  @Override
  public Optional<UUID> onboardingSelfie(UUID applicationId) {
    return Optional.ofNullable(newestOfEachKind("/v1/applications/" + applicationId).get("SELFIE"))
        .map(DocumentClient::fileId);
  }

  private Map<String, JsonNode> newestOfEachKind(String owner) {
    JsonNode items =
        answer(client.call("GET", owner + "/files?limit=100", null, Map.of(), Map.of()))
            .path("items");
    if (!items.isArray()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    Map<String, JsonNode> newest = new HashMap<>();
    // The list is newest first, so the first of a kind is the one that counts.
    for (JsonNode item : items) {
      newest.putIfAbsent(item.path("kind").asString(""), item);
    }
    return newest;
  }

  @Override
  public Optional<ChipFile> chip(UUID applicationId, UUID fileId) {
    String grant = grant(applicationId, fileId, "ekyc");
    return files.read(
        client.call("GET", "/v1/read-grants/" + grant + "/content", null, Map.of(), Map.of()));
  }

  private static UUID fileId(JsonNode file) {
    return UUID.fromString(file.path("fileId").asString(""));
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
}
