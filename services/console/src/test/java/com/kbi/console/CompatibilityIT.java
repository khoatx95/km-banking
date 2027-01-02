package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.console.application.model.CaseSummary;
import com.kbi.console.application.model.Findings;
import com.kbi.console.application.model.Identity;
import com.kbi.console.application.model.Objection;
import com.kbi.console.application.model.Proposed;
import com.kbi.console.application.model.Stopped;
import com.kbi.console.domain.Reason;
import com.kbi.console.domain.SupportOutcome;
import com.kbi.console.domain.SupportReason;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * What the console reads from review and onboarding is what their contracts say they send. A change
 * of theirs that drops or renames a field fails here.
 */
class CompatibilityIT {
  @Test
  @Tag("CONTRACT-006")
  void everyFieldThatIsReadIsInTheOwnersContract() {
    Map<String, Class<? extends Record>> read =
        Map.of(
            "Case", CaseSummary.class,
            "Proposed", Proposed.class,
            "Risk", Findings.Risk.class,
            "Ekyc", Findings.Ekyc.class,
            "Screening", Findings.Screening.class,
            "Match", Findings.Match.class,
            "FileRef", Findings.File.class,
            "Identity", Identity.class,
            "Objection", Objection.class);

    read.forEach((schema, type) ->
        assertThat(object(schemas("review"), schema, "properties").keySet())
            .as(schema)
            .containsAll(fields(type)));
    var items =
        object(schemas("onboarding"), "RecoveryList", "properties", "items", "items", "properties");
    assertThat(items.keySet()).containsAll(fields(Stopped.class));
  }

  @Test
  @Tag("CONTRACT-006")
  void theReasonsAreExactlyThoseThatReviewTakes() {
    Object reasons = object(schemas("review"), "Proposal", "properties", "reason").get("enum");

    assertThat(reasons).isEqualTo(Arrays.stream(Reason.values()).map(Reason::code).toList());
  }

  @Test
  @Tag("CONTRACT-006")
  void theSupportReasonsAndAnswersAreThoseOfIdentity() {
    var identity = schemas("identity");

    assertThat(object(identity, "SupportSuspension", "properties", "reasonCode").get("enum"))
        .isEqualTo(Arrays.stream(SupportReason.values()).map(Enum::name).toList());
    assertThat(object(identity, "SupportOutcome", "properties", "outcome").get("enum"))
        .isEqualTo(Arrays.stream(SupportOutcome.values()).map(Enum::name).toList());
  }

  private static List<String> fields(Class<? extends Record> type) {
    return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> object(Map<String, Object> from, String... names) {
    Map<String, Object> found = from;
    for (String name : names) {
      found = (Map<String, Object>) Objects.requireNonNull(found.get(name), name);
    }
    return found;
  }

  private static Map<String, Object> schemas(String service) {
    try {
      Map<String, Object> api =
          new Yaml().load(Files.readString(Path.of("../" + service + "/api/openapi.yaml")));
      return object(api, "components", "schemas");
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
  }
}
