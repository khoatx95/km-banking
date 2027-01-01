package com.kbi.risk.adapter.out.client;

import com.kbi.risk.application.port.out.CheckSources;
import com.kbi.risk.domain.EkycFacts;
import com.kbi.risk.domain.Refusal;
import com.kbi.risk.domain.RefusedException;
import com.kbi.risk.domain.ScreeningFacts;
import com.kbi.risk.domain.SimOwner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The check results in ekyc, screening and identity. An answer that cannot be read is no answer; a
 * check that does not exist, or belongs to another application, is a missing input.
 */
public class SourcesClient implements CheckSources {
  private static final Map<Integer, Refusal> REFUSALS = Map.of(404, Refusal.UNKNOWN);
  private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_.-]{1,60}");

  private final ServiceClient ekycService;
  private final ServiceClient screeningService;
  private final ServiceClient identityService;
  private final JsonMapper json;

  /** Creates the client from the connections to the three services. */
  public SourcesClient(
      ServiceClient ekycService,
      ServiceClient screeningService,
      ServiceClient identityService,
      JsonMapper json) {
    this.ekycService = ekycService;
    this.screeningService = screeningService;
    this.identityService = identityService;
    this.json = json;
  }

  @Override
  public Optional<EkycFacts> ekyc(UUID applicationId, UUID checkId) {
    return check(ekycService, applicationId, checkId)
        .map(found ->
            new EkycFacts(
                checkId,
                "PASSED"
                    .equals(
                        oneOf(found, "outcome", "PASSED", "INCONCLUSIVE", "RECAPTURE", "FAILED")),
                scores(found.path("evidence"))));
  }

  @Override
  public Optional<ScreeningFacts> screening(UUID applicationId, UUID checkId) {
    return check(screeningService, applicationId, checkId)
        .map(found ->
            new ScreeningFacts(
                checkId,
                "HIT".equals(oneOf(found, "outcome", "CLEAR", "HIT")),
                codes(found.path("reasonCodes"))));
  }

  @Override
  public SimOwner simOwner(UUID applicationId) {
    return read(identityService, "/v1/applications/" + applicationId + "/phone-owner-check")
        .map(found -> SimOwner.valueOf(oneOf(found, "outcome", "MATCH", "MISMATCH", "UNAVAILABLE")))
        .orElse(SimOwner.UNAVAILABLE);
  }

  private Optional<JsonNode> check(ServiceClient client, UUID applicationId, UUID checkId) {
    return read(client, "/v1/checks/" + checkId)
        .filter(found -> {
          String owner = found.path("applicationId").asString("");
          if (owner.isEmpty()) {
            throw new RefusedException(Refusal.UNAVAILABLE);
          }
          return applicationId.toString().equals(owner);
        });
  }

  private Optional<JsonNode> read(ServiceClient client, String path) {
    try {
      JsonNode found = json.readTree(client.call("GET", path, null, Map.of(), REFUSALS));
      // An empty or other answer is no answer: it must not read as a missing check.
      if (!found.isObject()) {
        throw new RefusedException(Refusal.UNAVAILABLE);
      }
      return Optional.of(found);
    } catch (JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.UNKNOWN) {
        return Optional.empty();
      }
      throw refused;
    }
  }

  private static EkycFacts.@Nullable Scores scores(JsonNode evidence) {
    if (evidence.isMissingNode() || evidence.isNull()) {
      return null;
    }
    return new EkycFacts.Scores(
        flag(evidence, "adult"),
        flag(evidence, "citizen"),
        score(evidence, "faceMatchScore"),
        score(evidence, "attackScore"),
        score(evidence, "textConfidence"));
  }

  private static String oneOf(JsonNode found, String field, String... values) {
    String value = found.path(field).asString("");
    if (!List.of(values).contains(value)) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return value;
  }

  private static boolean flag(JsonNode found, String field) {
    JsonNode value = found.path(field);
    if (!value.isBoolean()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return value.asBoolean();
  }

  private static @Nullable Double score(JsonNode found, String field) {
    JsonNode value = found.path(field);
    if (value.isMissingNode() || value.isNull()) {
      return null;
    }
    if (!value.isNumber() || value.asDouble() < 0 || value.asDouble() > 1) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return value.asDouble();
  }

  private static List<String> codes(JsonNode values) {
    if (!values.isArray()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    var codes = new ArrayList<String>();
    for (JsonNode value : values) {
      String code = value.asString("");
      if (!CODE.matcher(code).matches()) {
        throw new RefusedException(Refusal.UNAVAILABLE);
      }
      codes.add(code);
    }
    return codes;
  }
}
