package com.kbi.screening.adapter.out.client;

import com.kbi.screening.application.model.Applicant;
import com.kbi.screening.application.model.WatchlistResult;
import com.kbi.screening.application.port.out.CoreBankingGateway;
import com.kbi.screening.application.port.out.WatchlistGateway;
import com.kbi.screening.domain.MatchSource;
import com.kbi.screening.domain.PossibleMatch;
import com.kbi.screening.domain.RefusedException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The watchlists and the core banking system, reached through integration. An answer that is
 * missing or not understood is no answer: it is never read as a clear result.
 */
public class IntegrationClient implements WatchlistGateway, CoreBankingGateway {
  /** Every applicant is a Vietnamese citizen unless the data says otherwise (PRD-001 FR-040). */
  private static final String DEFAULT_NATIONALITY = "VN";

  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to integration. */
  public IntegrationClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Optional<WatchlistResult> search(
      UUID applicationId, String reference, Applicant applicant) {
    Map<String, Object> person = new LinkedHashMap<>();
    person.put("fullName", applicant.fullName());
    var born = applicant.dateOfBirth();
    if (born != null) {
      person.put("dateOfBirth", born.toString());
    }
    String nationality = applicant.nationality();
    person.put("nationality", nationality == null ? DEFAULT_NATIONALITY : nationality);
    return succeeded("/v1/watchlist/searches", applicationId, reference, person)
        .flatMap(IntegrationClient::matches);
  }

  @Override
  public Optional<Boolean> isCustomer(UUID applicationId, String reference, String identityNumber) {
    return succeeded(
            "/v1/core-banking/customer-searches",
            applicationId,
            reference,
            Map.of("identityNumber", identityNumber))
        // An answer without a result cannot say that there is no customer.
        .filter(result -> result.isObject())
        .map(result -> !result.path("customerReference").asString("").isEmpty());
  }

  private static Optional<WatchlistResult> matches(JsonNode result) {
    JsonNode found = result.path("matches");
    Instant asOf;
    try {
      asOf = Instant.parse(result.path("dataAsOf").asString(""));
    } catch (DateTimeParseException unknown) {
      return Optional.empty();
    }
    if (!found.isArray()) {
      return Optional.empty();
    }
    List<PossibleMatch> matches = new ArrayList<>();
    for (JsonNode match : found) {
      matches.add(
          new PossibleMatch(
              MatchSource.WATCHLIST,
              match.path("list").asString(""),
              match.path("listVersion").asString(""),
              // A match without a score counts in full.
              match.path("score").asDouble(1),
              match.path("topic").asString("")));
    }
    return Optional.of(new WatchlistResult(asOf, matches));
  }

  private Optional<JsonNode> succeeded(
      String path, UUID applicationId, String reference, Map<String, ?> data) {
    try {
      JsonNode answer =
          json.readTree(
              client.call(
                  "POST",
                  path,
                  json.writeValueAsString(
                      Map.of("applicationId", applicationId, "reference", reference, "data", data)),
                  Map.of(),
                  Map.of()));
      return "SUCCEEDED".equals(answer.path("outcome").asString(""))
          ? Optional.of(answer.path("result"))
          : Optional.empty();
    } catch (RefusedException | JacksonException unavailable) {
      return Optional.empty();
    }
  }
}
