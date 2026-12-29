package com.kbi.screening.adapter.out.client;

import com.kbi.screening.application.model.Applicant;
import com.kbi.screening.application.port.out.CustomerDataGateway;
import com.kbi.screening.domain.RefusedException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the applicant from the application service. */
public class CustomerDataClient implements CustomerDataGateway {
  /** The customer data holds alpha-3 codes, the watchlists take alpha-2 (ISO 3166-1). */
  private static final Map<String, String> COUNTRIES =
      Stream.of(Locale.getISOCountries())
          .collect(
              Collectors.toUnmodifiableMap(
                  code -> Locale.of("", code).getISO3Country(), Function.identity()));

  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client from the connection to application. */
  public CustomerDataClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public Optional<Applicant> applicant(UUID applicationId) {
    JsonNode values;
    try {
      values =
          json.readTree(
                  client.call(
                      "GET",
                      "/v1/applications/" + applicationId + "/data",
                      null,
                      Map.of(),
                      Map.of()))
              .path("values");
    } catch (RefusedException | JacksonException unavailable) {
      return Optional.empty();
    }
    String name = value(values, "fullName");
    String number = value(values, "identityNumber");
    if (name.isEmpty() || number.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        new Applicant(
            name,
            number,
            date(value(values, "dateOfBirth")),
            COUNTRIES.get(value(values, "nationality"))));
  }

  private static String value(JsonNode values, String field) {
    return values.path(field).path("value").asString("");
  }

  private static @Nullable LocalDate date(String text) {
    if (text.isEmpty()) {
      return null;
    }
    try {
      return LocalDate.parse(text);
    } catch (DateTimeParseException impossible) {
      // A day that does not exist, such as 30 February: searched without it.
      return null;
    }
  }
}
