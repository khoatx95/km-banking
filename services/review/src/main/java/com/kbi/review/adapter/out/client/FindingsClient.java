package com.kbi.review.adapter.out.client;

import com.kbi.review.application.model.EkycFindings;
import com.kbi.review.application.model.RiskFindings;
import com.kbi.review.application.model.ScreeningFindings;
import com.kbi.review.application.port.out.Findings;
import com.kbi.review.domain.Refusal;
import com.kbi.review.domain.RefusedException;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The decision in risk and the checks in ekyc and screening. One that does not exist, or belongs to
 * another application, is none.
 */
public class FindingsClient implements Findings {
  private static final Map<Integer, Refusal> REFUSALS = Map.of(404, Refusal.UNKNOWN);

  private final ServiceClient riskService;
  private final ServiceClient ekycService;
  private final ServiceClient screeningService;
  private final JsonMapper json;

  /** Creates the client from the connections to the three services. */
  public FindingsClient(
      ServiceClient riskService,
      ServiceClient ekycService,
      ServiceClient screeningService,
      JsonMapper json) {
    this.riskService = riskService;
    this.ekycService = ekycService;
    this.screeningService = screeningService;
    this.json = json;
  }

  @Override
  public Optional<RiskFindings> risk(UUID applicationId, UUID decisionId) {
    return read(riskService, "/v1/decisions/" + decisionId, applicationId)
        .map(found -> {
          JsonNode inputs = found.path("inputs");
          return new RiskFindings(
              Answered.code(found, "outcome"),
              (int) Answered.number(found, "score"),
              Answered.codes(found, "reasonCodes"),
              Answered.code(found, "policyVersion"),
              check(inputs.path("ekyc")),
              check(inputs.path("screening")),
              Answered.code(inputs, "simOwner"));
        });
  }

  @Override
  public Optional<EkycFindings> ekyc(UUID applicationId, UUID checkId) {
    return read(ekycService, "/v1/checks/" + checkId, applicationId)
        .map(found -> {
          JsonNode evidence = found.path("evidence");
          return new EkycFindings(
              Answered.code(found, "outcome"),
              Answered.codes(found, "reasonCodes"),
              Answered.optionalNumber(evidence, "faceMatchScore"),
              Answered.optionalNumber(evidence, "onboardingFaceMatchScore"),
              Answered.optionalNumber(evidence, "attackScore"),
              Answered.optionalNumber(evidence, "textConfidence"));
        });
  }

  @Override
  public Optional<ScreeningFindings> screening(UUID applicationId, UUID checkId) {
    return read(screeningService, "/v1/checks/" + checkId, applicationId)
        .map(found -> {
          var matches = new ArrayList<ScreeningFindings.Match>();
          for (JsonNode match : Answered.array(found, "matches")) {
            matches.add(
                new ScreeningFindings.Match(
                    Answered.code(match, "source"),
                    Answered.text(match, "list"),
                    Answered.text(match, "listVersion"),
                    Answered.number(match, "score"),
                    Answered.text(match, "topic")));
          }
          return new ScreeningFindings(
              Answered.code(found, "outcome"), Answered.codes(found, "reasonCodes"), matches);
        });
  }

  private static @Nullable UUID check(JsonNode input) {
    return input.isMissingNode() || input.isNull() ? null : Answered.id(input, "checkId");
  }

  private Optional<JsonNode> read(ServiceClient client, String path, UUID applicationId) {
    try {
      JsonNode found = Answered.object(json, client.call("GET", path, null, Map.of(), REFUSALS));
      return Optional.of(found)
          .filter(one -> applicationId.equals(Answered.id(one, "applicationId")));
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.UNKNOWN) {
        return Optional.empty();
      }
      throw refused;
    }
  }
}
