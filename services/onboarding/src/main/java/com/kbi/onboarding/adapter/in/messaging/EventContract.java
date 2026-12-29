package com.kbi.onboarding.adapter.in.messaging;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.beans.factory.config.YamlMapFactoryBean;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads an event and checks it against its schema in the published contract (DEC-011). */
public class EventContract {
  private static final List<String> INPUTS =
      List.of(
          "EkycCheckCompleted",
          "PhoneOwnerChecked",
          "ScreeningCheckCompleted",
          "RiskDecisionMade",
          "ReviewCaseDecided",
          "TermsSigned",
          "AccountCreated",
          "AttemptsExhausted",
          "CredentialDisabled",
          "TermsVoided",
          "AccountClosed",
          "LegalHoldChanged");

  private final JsonMapper json;
  private final Map<String, Schema> schemas;

  /** Creates the event contract from its collaborators. */
  public EventContract(JsonMapper json) {
    this.json = json;
    YamlMapFactoryBean yaml = new YamlMapFactoryBean();
    yaml.setResources(new ClassPathResource("contracts/asyncapi.yaml"));
    Map<String, Object> document = Objects.requireNonNull(yaml.getObject(), "contract");
    Object components = Objects.requireNonNull(document.get("components"), "components");
    SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
    this.schemas =
        INPUTS.stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    name -> name,
                    name ->
                        registry.getSchema(
                            json.writeValueAsString(
                                Map.of(
                                    "$ref",
                                    "#/components/schemas/" + name,
                                    "components",
                                    components)))));
  }

  JsonNode read(String schema, String payload) {
    JsonNode event;
    try {
      event = json.readTree(payload);
    } catch (JacksonException broken) {
      throw new InvalidEventException("the event is not JSON", broken);
    }
    List<Error> errors = Objects.requireNonNull(schemas.get(schema), schema).validate(event);
    if (!errors.isEmpty()) {
      // Only the places are named: the values of a broken event may be anything.
      throw new InvalidEventException(
          "the event breaks "
              + schema
              + " at "
              + errors.stream()
                  .map(error -> error.getInstanceLocation() + " " + error.getKeyword())
                  .distinct()
                  .limit(5)
                  .collect(Collectors.joining(", ")));
    }
    return event;
  }
}
