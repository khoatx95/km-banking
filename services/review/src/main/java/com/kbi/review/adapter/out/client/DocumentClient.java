package com.kbi.review.adapter.out.client;

import com.kbi.review.application.model.Content;
import com.kbi.review.application.model.FileRef;
import com.kbi.review.application.model.Identity;
import com.kbi.review.application.port.out.Files;
import com.kbi.review.domain.Refusal;
import com.kbi.review.domain.RefusedException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The files of the applicant in document, each read once with a grant for review. */
public class DocumentClient implements Files {
  private static final Map<Integer, Refusal> REFUSALS = Map.of(404, Refusal.UNKNOWN);

  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to document. */
  public DocumentClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public List<FileRef> list(UUID applicationId) {
    return files("/v1/applications/" + applicationId);
  }

  @Override
  public List<FileRef> captures(UUID recoveryId) {
    return files("/v1/recoveries/" + recoveryId);
  }

  private List<FileRef> files(String owner) {
    String path = owner + "/files?limit=100";
    JsonNode page = Answered.object(json, client.call("GET", path, null, Map.of(), Map.of()));
    var files = new ArrayList<FileRef>();
    for (JsonNode item : Answered.array(page, "items")) {
      files.add(
          new FileRef(
              Answered.id(item, "fileId"),
              Answered.code(item, "kind"),
              Answered.time(item, "uploadedAt")));
    }
    return files;
  }

  @Override
  public Content read(UUID applicationId, UUID fileId) {
    String body =
        json.writeValueAsString(
            Map.of(
                "applicationId",
                applicationId.toString(),
                "fileId",
                fileId.toString(),
                "reader",
                "review",
                "purpose",
                "case-review"));
    String grant =
        Answered.text(
            Answered.object(json, client.call("POST", "/v1/read-grants", body, Map.of(), REFUSALS)),
            "grant");
    if (!grant.matches("[A-Za-z0-9_-]{43}")) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return client.download("/v1/read-grants/" + grant + "/content", REFUSALS);
  }

  @Override
  public Identity identity(UUID applicationId, UUID fileId) {
    byte[] bytes = read(applicationId, fileId).bytes();
    try {
      JsonNode chip = personalData(json.readTree(new String(bytes, StandardCharsets.UTF_8)));
      String number = chip.path("identityNumber").asString("");
      String name = chip.path("fullName").asString("");
      String born = chip.path("dateOfBirth").asString("");
      // The applicant wrote this file: a broken one is shown as unreadable, not as a failure.
      if (number.isEmpty() || name.isEmpty() || born.isEmpty()) {
        throw new RefusedException(Refusal.UNREADABLE);
      }
      return new Identity(number, name, born);
    } catch (JacksonException | IllegalArgumentException broken) {
      throw new RefusedException(Refusal.UNREADABLE, broken);
    }
  }

  /**
   * Data group 13 of the chip (DEC-047). A file captured before that format holds the values
   * itself.
   */
  private JsonNode personalData(JsonNode file) {
    JsonNode group = file.path("dataGroups").path("13");
    return group.isString() ? json.readTree(Base64.getDecoder().decode(group.asString())) : file;
  }
}
