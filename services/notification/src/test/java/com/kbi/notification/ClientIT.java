package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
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

  private Applicant told(String status) {
    Applicant applicant = applicant();
    var stored =
        api()
            .send(
                "PUT",
                "/v1/applications/" + applicant.application() + "/push-target",
                step(applicant.application()),
                "{\"deviceToken\":\"device\"}",
                "application/json");
    assertThat(stored.status()).isEqualTo(204);
    changes(applicant.application(), status);
    return applicant;
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsReachTheThreeServicesWithTheirTokens() {
    Applicant applicant = told("COMPLETED");

    dispatchToTheEnd(applicant.application());

    for (String read : List.of("/contact", "/data")) {
      var call = others().received("/" + applicant.application() + read).getLast();
      assertThat(call.method()).isEqualTo("GET");
      assertThat(call.headers().get("authorization")).isEqualTo("Bearer service-token");
    }
    for (String operation : List.of(PUSH, SMS, EMAIL)) {
      var call = others().sent(operation, applicant.application()).getLast();
      assertThat(call.method()).isEqualTo("POST");
      assertThat(call.headers().get("authorization")).isEqualTo("Bearer service-token");
    }
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-identity"))
        .anyMatch(call -> call.body().contains("scope=aud-application"))
        .anyMatch(call -> call.body().contains("scope=aud-integration"));
  }

  @Test
  void theRequestsFollowTheContractOfIntegration() {
    Applicant applicant = told("COMPLETED");
    dispatchToTheEnd(applicant.application());

    for (var sent :
        Map.of(PUSH, "SendPushRequest", SMS, "SendSmsRequest", EMAIL, "SendEmailRequest")
            .entrySet()) {
      var body = others().sent(sent.getKey(), applicant.application()).getLast().body();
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
      final Applicant applicant = told("SIGNING_PENDING");
      others().failing.put("/v1/push/", status);
      dispatch();
      others().reset();
      assertThat(tries(applicant.application(), "PUSH")).as("%s", status).doesNotContain("SENT");
    }
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    Applicant applicant = told("SIGNING_PENDING");
    others().delayed.put("/contact", 8_000L);
    letDue(applicant.application());
    Instant asked = Instant.now();

    dispatch();

    assertThat(Duration.between(asked, Instant.now()))
        .isBetween(Duration.ofSeconds(5), Duration.ofSeconds(10));
    assertThat(tries(applicant.application(), "SMS")).startsWith("UNAVAILABLE");
  }

  @Test
  @Tag("RESOURCE-003")
  void theConnectionsToTheServicesAreReused() {
    Applicant first = told("SIGNING_PENDING");
    Applicant second = told("SIGNING_PENDING");
    Applicant third = told("SIGNING_PENDING");

    dispatch();

    var calls =
        Stream.of(first, second, third)
            .flatMap(applicant -> others().sent(PUSH, applicant.application()).stream())
            .toList();
    assertThat(calls).hasSize(3);
    assertThat(calls.stream().map(Others.Request::connection).distinct().count()).isLessThan(3);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    others().failing.put("/v1/push/", 500);
    for (int call = 0; call < 20; call++) {
      told("SIGNING_PENDING");
    }
    dispatch();
    int calls = others().received("/v1/push/").size();

    Applicant refused = told("SIGNING_PENDING");
    dispatch();

    assertThat(others().received("/v1/push/")).hasSize(calls);
    assertThat(tries(refused.application(), "PUSH")).startsWith("UNAVAILABLE");
    others().reset();
    // The breaker stays open for 10 seconds.
    await().pollDelay(Duration.ofSeconds(11)).atMost(Duration.ofSeconds(15)).until(() -> true);
    Applicant later = told("SIGNING_PENDING");
    dispatch();
    assertThat(tries(later.application(), "PUSH")).containsExactly("SENT");
  }
}
