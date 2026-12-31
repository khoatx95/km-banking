package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** What an owner refuses keeps its status and a listed reason, never its words (FR-009). */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RefusalIT extends Stack {
  private static final String APPLICATION = "/v1/applications/" + ID;

  private void refuses(int status, String body) {
    ONBOARDING.status = status;
    ONBOARDING.contentType = "application/problem+json";
    ONBOARDING.answer = body.getBytes(StandardCharsets.UTF_8);
  }

  private HttpResponse<String> status() {
    return send(customer(APPLICATION).GET());
  }

  @Test
  @Tag("ERR-001")
  @Tag("ERR-002")
  @Tag("ERR-005")
  @Tag("EXT-006")
  @Tag("API-007")
  @Tag("CONTRACT-007")
  @Tag("CONTRACT-004")
  void listedReasonComesThroughAndNothingElse() {
    for (int status : new int[] {400, 404, 409, 410, 413, 415, 422, 429}) {
      refuses(
          status,
          "{\"reason\":\"NOT_ALLOWED_NOW\",\"detail\":\"row 7 of table application at db-1\"}");

      var answer = status();

      assertThat(answer.statusCode()).isEqualTo(status);
      assertThat(answer.headers().firstValue("Content-Type").orElseThrow())
          .startsWith("application/problem+json");
      assertThat(answer.body())
          .contains("\"reason\":\"NOT_ALLOWED_NOW\"")
          .doesNotContain("row 7")
          .doesNotContain("db-1");
      assertThat(Contracts.problems("Problem", answer.body())).isEmpty();
    }
  }

  @Test
  @Tag("ERR-004")
  @Tag("ERR-005")
  void unknownReasonBecomesTheGeneralOne() {
    for (String body :
        new String[] {
          "{\"reason\":\"SANCTIONS_HIT\"}", "{\"reason\":7}", "{}", "not JSON", "<html>x</html>"
        }) {
      refuses(409, body);

      var answer = status();

      assertThat(answer.statusCode()).isEqualTo(409);
      assertThat(answer.body()).contains("\"reason\":\"REFUSED\"").doesNotContain("SANCTIONS");
    }
  }

  @Test
  @Tag("ERR-003")
  @Tag("EXT-006")
  @Tag("EXT-008")
  void everyFailureOfAnOwnerIsUnavailable() {
    for (int status : new int[] {500, 502, 503, 301, 204}) {
      refuses(status, status == 204 ? "" : "{\"reason\":\"STACK\",\"detail\":\"at com.kbi\"}");

      var answer = status();

      if (status == 204) {
        assertThat(answer.statusCode()).isEqualTo(204);
      } else {
        assertThat(answer.statusCode()).as("%s", status).isEqualTo(503);
        assertThat(answer.headers().firstValue("Retry-After")).contains("5");
        assertThat(answer.body()).contains("\"reason\":\"UNAVAILABLE\"").doesNotContain("com.kbi");
      }
    }
  }

  @Test
  @Tag("EXT-006")
  void theWaitThatTheOwnerNamesIsPassedOn() {
    refuses(429, "{\"reason\":\"TOO_MANY_CODES\"}");
    ONBOARDING.answerHeaders = Map.of("Retry-After", "120");

    var answer = status();

    assertThat(answer.statusCode()).isEqualTo(429);
    assertThat(answer.headers().firstValue("Retry-After")).contains("120");
  }

  @Test
  @Tag("EXT-008")
  @Tag("ERR-003")
  void ownerThatEndsTheConnectionIsAnsweredWith503() {
    ONBOARDING.status = 0;

    var answer = status();

    assertThat(answer.statusCode()).isEqualTo(503);
    assertThat(answer.body()).doesNotContain("Exception").doesNotContain("localhost");
  }

  // With a token still held from an earlier test, the step would be sent.
  @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
  @Test
  @Tag("ERR-003")
  @Tag("EXT-008")
  void withoutOwnTokenTheStepIsNotSent() {
    for (String answer : new String[] {"{}", "not JSON"}) {
      KEYCLOAK.answer = answer.getBytes(StandardCharsets.UTF_8);
      var refused =
          send(request(APPLICATION + "/challenges").POST(HttpRequest.BodyPublishers.noBody()));
      assertThat(refused.statusCode()).isEqualTo(503);
    }
    KEYCLOAK.status = 401;
    assertThat(
            send(request(APPLICATION + "/challenges").POST(HttpRequest.BodyPublishers.noBody()))
                .statusCode())
        .isEqualTo(503);
    assertThat(IDENTITY.received).isEmpty();
  }

  @Test
  @Tag("API-002")
  @Tag("API-005")
  @Tag("API-006")
  @Tag("API-010")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-003")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  void whatDoesNotFitTheContractIsRefusedHere() {
    var noKey = send(json(customer(APPLICATION + "/consents"), "POST", "{}"));
    var badKey =
        send(
            json(customer(APPLICATION + "/consents"), "POST", "{}")
                .header("Idempotency-Key", "with space"));
    var badId = send(customer("/v1/applications/not-an-id").GET());
    var badType =
        send(
            customer(APPLICATION + "/consents")
                .header("Idempotency-Key", "k")
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("x")));
    var badMethod = send(customer(APPLICATION).DELETE());
    var unknown = send(customer("/v1/dead-letter-replays").POST(noBody()));

    assertThat(noKey.statusCode()).isEqualTo(400);
    assertThat(badKey.statusCode()).isEqualTo(400);
    assertThat(badId.statusCode()).isEqualTo(400);
    assertThat(badType.statusCode()).isEqualTo(415);
    assertThat(badMethod.statusCode()).isEqualTo(405);
    assertThat(unknown.statusCode()).isEqualTo(404);
    for (var answer : java.util.List.of(noKey, badKey, badId, badType, badMethod, unknown)) {
      assertThat(answer.headers().firstValue("Content-Type").orElseThrow())
          .startsWith("application/problem+json");
      assertThat(Contracts.problems("Problem", answer.body())).isEmpty();
    }
    assertThat(ONBOARDING.received).isEmpty();
  }

  private static HttpRequest.BodyPublisher noBody() {
    return HttpRequest.BodyPublishers.noBody();
  }
}
