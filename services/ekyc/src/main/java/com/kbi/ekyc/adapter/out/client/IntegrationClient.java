package com.kbi.ekyc.adapter.out.client;

import com.kbi.ekyc.application.model.Score;
import com.kbi.ekyc.application.model.TextResult;
import com.kbi.ekyc.application.port.out.Verification;
import com.kbi.ekyc.domain.CardText;
import com.kbi.ekyc.domain.ChipData;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import com.kbi.ekyc.domain.Registered;
import com.kbi.ekyc.domain.SignedHashes;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The national identity system and the eKYC vendor, reached through integration. A missing or
 * unreadable part of an answer is no answer: it is never read as a passed check.
 */
public class IntegrationClient implements Verification {
  private static final Map<Integer, Refusal> REFUSALS = Map.of(422, Refusal.UNREADABLE);

  private final ServiceClient nationalId;
  private final ServiceClient vendor;
  private final JsonMapper json;

  /**
   * Creates the client from the connections to integration; the calls to the vendor move images and
   * may take longer.
   */
  public IntegrationClient(ServiceClient nationalId, ServiceClient vendor, JsonMapper json) {
    this.nationalId = nationalId;
    this.vendor = vendor;
    this.json = json;
  }

  @Override
  public Optional<SignedHashes> signedHashes(UUID applicationId, String reference, ChipData chip) {
    Optional<JsonNode> result =
        result(
            nationalId,
            "/v1/national-id/chip-verifications",
            applicationId,
            reference,
            Map.of(
                "documentNumber", chip.documentNumber(), "securityObject", chip.securityObject()));
    if (result.isEmpty()) {
      return Optional.empty();
    }
    JsonNode authentic = result.get().path("authentic");
    if (!authentic.isBoolean()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return authentic.asBoolean()
        ? Optional.of(Answers.signedHashes(result.get()))
        : Optional.empty();
  }

  @Override
  public Optional<Registered> registered(
      UUID applicationId, String reference, String identityNumber, String consent) {
    return result(
            nationalId,
            "/v1/national-id/identity-data",
            applicationId,
            reference,
            Map.of("identityNumber", identityNumber, "consentReference", consent))
        .map(found -> new Registered(Answers.text(found, "fullName"), Answers.born(found)));
  }

  @Override
  public Optional<TextResult> cardText(
      UUID applicationId, String reference, List<String> front, List<String> back) {
    return result(
            vendor,
            "/v1/ekyc-vendor/text-extractions",
            applicationId,
            reference,
            Map.of("front", grants(front), "back", grants(back)))
        .map(found ->
            new TextResult(
                new CardText(
                    found.path("fields").path("identityNumber").asString(""),
                    found.path("fields").path("fullName").asString(""),
                    Answers.score(found, "confidence")),
                Answers.text(found, "modelVersion")));
  }

  @Override
  public Optional<Score> likeness(
      UUID applicationId, String reference, List<String> portrait, List<String> selfie) {
    return result(
            vendor,
            "/v1/ekyc-vendor/face-matches",
            applicationId,
            reference,
            Map.of("portrait", grants(portrait), "selfie", grants(selfie)))
        .map(Answers::modelScore);
  }

  @Override
  public Optional<Score> attack(UUID applicationId, String reference, List<String> selfie) {
    return result(
            vendor,
            "/v1/ekyc-vendor/attack-detections",
            applicationId,
            reference,
            Map.of("selfie", grants(selfie)))
        .map(Answers::modelScore);
  }

  private static Map<String, List<String>> grants(List<String> grants) {
    return Map.of("grants", grants);
  }

  /** The result of a succeeded operation; empty when the provider declined. */
  private Optional<JsonNode> result(
      ServiceClient client,
      String path,
      UUID applicationId,
      String reference,
      Map<String, ?> data) {
    String body =
        json.writeValueAsString(
            Map.of("applicationId", applicationId, "reference", reference, "data", data));
    JsonNode answer;
    try {
      answer = json.readTree(client.call("POST", path, body, Map.of(), REFUSALS));
    } catch (JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
    String outcome = answer.path("outcome").asString("");
    if ("DECLINED".equals(outcome)) {
      return Optional.empty();
    }
    JsonNode result = answer.path("result");
    if (!"SUCCEEDED".equals(outcome) || !result.isObject()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return Optional.of(result);
  }
}
