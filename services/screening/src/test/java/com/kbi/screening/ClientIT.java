package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.screening.application.model.Delivery;
import com.kbi.screening.application.port.in.CommandUseCase;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

/** The calls to the application and integration services, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  private static final String WATCHLIST = "watchlist/searches";
  private static final String CUSTOMERS = "customer-searches";

  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void check(UUID application) {
    commands.screen(
        new Delivery(UUID.randomUUID(), application, nextSequence()), UUID.randomUUID());
  }

  private static int lookups(UUID application) {
    return others().received("/" + application + "/data").size();
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsCarryTheTokenAndTheBodiesOfTheContracts() {
    Applicant applicant = applicant();

    check(applicant.application());

    var data = others().received("/" + applicant.application() + "/data").getFirst();
    assertThat(data.method()).isEqualTo("GET");
    assertThat(data.headers().get("authorization")).isEqualTo("Bearer service-token");
    var watchlist = others().received(WATCHLIST).getLast();
    var search = Events.JSON.readTree(watchlist.body());
    assertThat(watchlist.method()).isEqualTo("POST");
    assertThat(watchlist.headers().get("content-type")).isEqualTo("application/json");
    assertThat(search.get("data").get("nationality").asString()).isEqualTo("VN");
    assertThat(search.get("data").get("dateOfBirth").asString()).isEqualTo("1990-02-03");
    String integration = "../../integration/api/openapi.yaml";
    assertThat(Contracts.problems(integration, "SearchWatchlistsRequest", search)).isEmpty();
    var customers = Events.JSON.readTree(others().received(CUSTOMERS).getLast().body());
    assertThat(Contracts.problems(integration, "FindCustomerRequest", customers)).isEmpty();
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-integration"))
        .anyMatch(call -> call.body().contains("scope=aud-application"));
  }

  @Test
  @Tag("EXT-006")
  void theStubsAnswerAsTheContractsOfTheOtherServicesSay() {
    var applicant = Others.applicant("NGUYEN VAN A", newNumber());
    String integration = "../../integration/api/openapi.yaml";

    assertThat(
            Contracts.problems(
                "../../application/api/openapi.yaml",
                "DataVersion",
                Events.JSON.readTree(applicant)))
        .isEmpty();
    assertThat(
            Contracts.problems(
                integration,
                "SearchWatchlistsResult",
                Events.JSON.readTree(
                    others().search("{\"dataAsOf\": \"2026-12-20T00:00:00Z\", \"matches\": []}"))))
        .isEmpty();
    assertThat(
            Contracts.problems(
                integration,
                "FindCustomerResult",
                Events.JSON.readTree(others().search("{\"customerReference\": \"C-1\"}"))))
        .isEmpty();
  }

  @Test
  @Tag("EXT-008")
  void unreadableAnswerIsNeverReadAsClear() {
    Applicant applicant = applicant();
    others().watchlist = "\"none\"";

    check(applicant.application());
    others().reset();
    others().records = "null";
    check(applicant.application());
    others().reset();
    others().failing.put("/data", 404);
    check(applicant.application());

    assertThat(rows("screening_check", applicant.application())).isZero();
    assertThat(events(applicant.application(), COMPLETED)).isEmpty();
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    Applicant applicant = applicant();
    others().delayed.put(WATCHLIST, 15_000L);
    Instant asked = Instant.now();

    check(applicant.application());

    assertThat(Duration.between(asked, Instant.now()))
        .isBetween(Duration.ofSeconds(12), Duration.ofSeconds(14));
    assertThat(rows("screening_check", applicant.application())).isZero();
    others().reset();
    check(applicant.application());
    assertThat(events(applicant.application(), COMPLETED)).hasSize(1);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    others().failing.put("/data", 500);
    for (int call = 0; call < 10; call++) {
      check(application);
    }
    int calls = lookups(application);

    check(application);

    assertThat(lookups(application)).isEqualTo(calls);
    others().reset();
    await()
        .atMost(Duration.ofSeconds(30))
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() -> {
          check(application);
          assertThat(rows("screening_check", application)).isPositive();
        });
  }
}
