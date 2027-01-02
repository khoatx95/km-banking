package com.kbi.document.adapter.out.client;

import com.kbi.document.application.model.StartedSigning;
import com.kbi.document.application.port.out.SignatureGateway;
import com.kbi.document.domain.RefusedException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The e-signature provider, reached through integration. An answer that is missing or not
 * understood is no answer.
 */
public class SignatureClient implements SignatureGateway {
  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to integration. */
  public SignatureClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Optional<StartedSigning> start(
      UUID applicationId, String reference, String digest, String name) {
    return call(
            "/v1/e-signature/signings",
            applicationId,
            reference,
            Map.of("digest", digest, "signerName", name))
        .flatMap(SignatureClient::started);
  }

  @Override
  public Optional<byte[]> evidence(UUID applicationId, String reference, String signingReference) {
    return call(
            "/v1/e-signature/evidence-requests",
            applicationId,
            reference,
            Map.of("signingReference", signingReference))
        .filter(answer -> "SUCCEEDED".equals(answer.path("outcome").asString("")))
        .map(answer -> answer.path("result"))
        .filter(JsonNode::isObject)
        .map(result -> json.writeValueAsString(result).getBytes(StandardCharsets.UTF_8));
  }

  private static Optional<StartedSigning> started(JsonNode answer) {
    UUID operationId;
    try {
      operationId = UUID.fromString(answer.path("operationId").asString(""));
    } catch (IllegalArgumentException broken) {
      return Optional.empty();
    }
    String reference = answer.path("providerReference").asString("");
    return switch (answer.path("outcome").asString("")) {
      case "SUCCEEDED" ->
          reference.isEmpty()
              ? Optional.empty()
              : Optional.of(new StartedSigning(true, operationId, reference));
      case "DECLINED" -> Optional.of(new StartedSigning(false, operationId, null));
      default -> Optional.empty();
    };
  }

  private Optional<JsonNode> call(
      String path, UUID applicationId, String reference, Map<String, ?> data) {
    try {
      return Optional.of(
          json.readTree(
              client.callOnce(
                  path,
                  reference,
                  numbered ->
                      json.writeValueAsString(
                          Map.of(
                              "applicationId", applicationId, "reference", numbered, "data", data)),
                  Map.of())));
    } catch (RefusedException | JacksonException unavailable) {
      return Optional.empty();
    }
  }
}
