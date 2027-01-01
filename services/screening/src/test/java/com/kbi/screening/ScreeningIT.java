package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** What a screening finds and what it records (PRD-001 FR-026 to FR-028). */
class ScreeningIT extends Stack {
  @Autowired MeterRegistry metrics;

  @AfterEach
  void repair() {
    others().reset();
  }

  private double postponed() {
    var counter = metrics.find("kbi.screening.checks.postponed").counter();
    return counter == null ? 0 : counter.count();
  }

  private String version(JsonNode result, String list) {
    return owner()
        .sql("select list_versions from screening_check where screening_id = :id")
        .param("id", UUID.fromString(result.get("checkId").asString()))
        .query(String.class)
        .single()
        .lines()
        .filter(line -> line.startsWith(list + "\t"))
        .map(line -> line.substring(list.length() + 1))
        .findFirst()
        .orElseThrow();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void applicantThatNothingMatchesIsClearWithTheListsThatWereSearched() {
    Applicant applicant = applicant();

    JsonNode result = screen(applicant.application());

    assertThat(result.get("outcome").asString()).isEqualTo("CLEAR");
    assertThat(reasons(result)).isEmpty();
    assertThat(version(result, "watchlist-data")).isEqualTo("2026-12-20T00:00:00Z");
    assertThat(version(result, "blocklist")).isNotBlank();
    assertThat(audited(applicant.application())).containsExactly("applicant-screened");
    var event = Events.JSON.readTree(events(applicant.application(), COMPLETED).getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "ScreeningCheckCompleted", event)).isEmpty();
  }

  @Test
  @Tag("FLOW-003")
  void listedPersonIsHitAndWeakMatchIsNot() {
    others().watchlist =
        "[{\"list\":\"sanctions\",\"listVersion\":\"7\",\"score\":0.95,\"topic\":\"sanction\"},"
            + "{\"list\":\"pep\",\"listVersion\":\"3\",\"score\":0.4,\"topic\":\"pep\"}]";
    Applicant applicant = applicant();

    JsonNode result = screen(applicant.application());

    assertThat(result.get("outcome").asString()).isEqualTo("HIT");
    assertThat(reasons(result)).containsExactly("watchlist-match");
    assertThat(
            owner()
                .sql("select list_name from possible_match where screening_id = :id")
                .param("id", UUID.fromString(result.get("checkId").asString()))
                .query(String.class)
                .list())
        .containsExactly("sanctions");
  }

  @Test
  void numberOnTheBlocklistInForceIsHit() {
    Applicant applicant = applicant();
    UUID importId = proposed("alice", applicant.number());
    assertThat(reasons(screen(applicant.application()))).doesNotContain("blocklist-match");

    assertThat(approve(compliance("bob"), importId, applicant.number()).status()).isEqualTo(200);
    JsonNode result = screen(applicant.application());

    assertThat(reasons(result)).containsExactly("blocklist-match");
    assertThat(version(result, "blocklist")).isNotEqualTo("none");
  }

  @Test
  void existingCustomerIsHit() {
    others().records = "{\"customerReference\":\"C-1\"}";

    assertThat(reasons(screen(applicant().application()))).containsExactly("existing-customer");
  }

  @Test
  void anotherOpenApplicationWithTheSameNumberIsHitUntilItEnds() {
    Applicant first = applicant();
    screen(first.application());
    Applicant second = applicant("NGUYEN VAN A", first.number());

    assertThat(reasons(screen(second.application()))).containsExactly("open-application");

    publish(STATUS, statusChanged(first.application(), "CANCELLED", nextSequence()));
    publish(STATUS, statusChanged(second.application(), "CANCELLED", nextSequence()));
    Applicant third = applicant("NGUYEN VAN A", first.number());
    assertThat(screen(third.application()).get("outcome").asString()).isEqualTo("CLEAR");
  }

  @Test
  @Tag("IDEM-003")
  @Tag("FLOW-007")
  void commandSentAgainIsAnsweredWithTheStoredResult() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    publish(REQUESTED, request(applicant.application(), command));
    final int searches = others().received("watchlist/searches").size();
    String first = result(applicant.application()).get("checkId").asString();

    publish(REQUESTED, request(applicant.application(), command));

    assertThat(events(applicant.application(), COMPLETED)).hasSize(2);
    assertThat(result(applicant.application()).get("checkId").asString()).isEqualTo(first);
    assertThat(rows("screening_check", applicant.application())).isEqualTo(1);
    assertThat(others().received("watchlist/searches")).hasSize(searches);
  }

  @Test
  @Tag("FLOW-004")
  @Tag("IDEM-006")
  @Tag("RESOURCE-003")
  void searchThatCannotBeDoneGivesNoResultAndIsDoneWhenAskedAgain() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    final double before = postponed();
    others().outcome = "DECLINED";

    Events.publish(REQUESTED, request(applicant.application(), command));
    await().atMost(Duration.ofSeconds(30)).until(() -> postponed() > before);

    assertThat(events(applicant.application(), COMPLETED)).isEmpty();
    assertThat(rows("screening_check", applicant.application())).isZero();
    others().reset();
    publish(REQUESTED, request(applicant.application(), command));
    assertThat(result(applicant.application()).get("outcome").asString()).isEqualTo("CLEAR");
  }

  @Test
  void applicationWithoutDataIsNotScreened() {
    UUID application = UUID.randomUUID();
    final double before = postponed();

    Events.publish(REQUESTED, request(application, UUID.randomUUID()));
    await().atMost(Duration.ofSeconds(30)).until(() -> postponed() > before);

    assertThat(rows("screening_check", application)).isZero();
  }
}
