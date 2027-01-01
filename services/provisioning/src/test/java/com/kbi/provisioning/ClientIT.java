package com.kbi.provisioning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** The calls to application and integration, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  @AfterEach
  void repair() {
    others().reset();
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsReachBothServicesWithTheirTokens() {
    Applicant applicant = approved();

    provision(applicant);

    var read = others().received("/" + applicant.application() + "/data").getLast();
    assertThat(read.method()).isEqualTo("GET");
    assertThat(read.headers().get("authorization")).isEqualTo("Bearer service-token");
    for (String operation :
        List.of("reference-searches", "customer-searches", "customers", "accounts")) {
      var call = others().bank(operation, applicant.application()).getLast();
      assertThat(call.method()).isEqualTo("POST");
      assertThat(call.headers().get("authorization")).isEqualTo("Bearer service-token");
    }
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-application"))
        .anyMatch(call -> call.body().contains("scope=aud-integration"));
  }

  @Test
  void theRequestsFollowTheContractOfIntegration() {
    Applicant applicant = approved();
    provision(applicant);
    publish(CLOSURE, closure(applicant.application(), UUID.randomUUID()));

    for (var sent :
        Map.of(
                "reference-searches", "FindByReferenceRequest",
                "customer-searches", "FindCustomerRequest",
                "customers", "CreateCustomerRequest",
                "accounts", "CreateAccountRequest",
                "closures", "CloseRecordsRequest")
            .entrySet()) {
      var body = others().bank(sent.getKey(), applicant.application()).getLast().body();
      assertThat(
              Contracts.problems(
                  "../../integration/api/openapi.yaml",
                  sent.getValue(),
                  Events.JSON.readTree(body)))
          .as(body)
          .isEmpty();
    }
  }

  @Test
  @Tag("EXT-006")
  @Tag("EXT-008")
  void refusalErrorAndUnreadableAnswerAreNoSuccess() {
    for (int status : new int[] {200, 403, 500}) {
      Applicant applicant = approved();
      others().failing.put("/v1/core-banking/reference-searches", status);
      provision(applicant);
      others().reset();
      assertThat(tries(applicant.application())).as("%s", status).containsExactly("unavailable");
    }
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    Applicant applicant = approved();
    others().delayed.put("/data", 8_000L);
    Instant asked = Instant.now();

    provision(applicant);

    assertThat(Duration.between(asked, Instant.now()))
        .isBetween(Duration.ofSeconds(5), Duration.ofSeconds(10));
    assertThat(tries(applicant.application())).containsExactly("unavailable");
  }

  // A client takes its idle connections in turn. The connections that another test class left in
  // it would each be used once, as new ones would be, so this test starts with its own.
  @Test
  @Tag("RESOURCE-003")
  @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
  void theConnectionsToTheServicesAreReused() {
    Applicant applicant = approved();

    provision(applicant);
    publish(CLOSURE, closure(applicant.application(), UUID.randomUUID()));

    var calls = others().bank("", applicant.application());
    assertThat(calls).hasSizeGreaterThanOrEqualTo(6);
    assertThat(calls.stream().map(Others.Request::connection).distinct().count())
        .isLessThan(calls.size() / 2);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    others().failing.put("/v1/core-banking/", 500);
    for (int call = 0; call < 20; call++) {
      provision(approved());
    }
    int calls = others().received("/v1/core-banking/").size();

    Applicant refused = approved();
    provision(refused);

    assertThat(others().received("/v1/core-banking/")).hasSize(calls);
    others().reset();
    // The breaker stays open for 10 seconds.
    await().pollDelay(Duration.ofSeconds(11)).atMost(Duration.ofSeconds(15)).until(() -> true);
    Applicant later = approved();
    provision(later);
    assertThat(state(later.application())).isEqualTo("COMPLETED");
  }
}
