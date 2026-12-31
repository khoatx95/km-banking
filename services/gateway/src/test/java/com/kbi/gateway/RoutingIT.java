package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The two routes, and what is passed on (PRD-004 FR-001, FR-006). */
class RoutingIT extends Stack {
  @Test
  @Tag("API-001")
  @Tag("EXT-001")
  void theTwoRoutesReachTheirServices() {
    var app = get("/api/v1/applications/abc?status=PENDING&limit=5");
    var console = get("/console/cases");

    assertThat(app.statusCode()).isEqualTo(200);
    assertThat(APP.last().method()).isEqualTo("GET");
    assertThat(APP.last().path()).isEqualTo("/v1/applications/abc");
    assertThat(APP.last().query()).contains("status=PENDING").contains("limit=5");
    assertThat(console.statusCode()).isEqualTo(200);
    assertThat(CONSOLE.last().path()).isEqualTo("/console/cases");
    assertThat(APP.received).hasSize(1);
  }

  @Test
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  @Tag("API-010")
  @Tag("CONTRACT-006")
  void theProofTheKeyAndTheBodyArriveUnchangedOnce() {
    String body = "{\"version\":\"1\"}";

    var answer =
        send(
            request("/api/v1/applications/abc/submissions")
                .header("Authorization", "Bearer step-token")
                .header("Idempotency-Key", "key-1")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)));

    assertThat(answer.body()).isEqualTo("{\"from\":\"upstream\"}");
    assertThat(answer.headers().firstValue("Cache-Control")).contains("no-store");
    assertThat(APP.received).hasSize(1);
    var received = APP.last();
    assertThat(received.method()).isEqualTo("POST");
    assertThat(received.headers())
        .containsEntry("authorization", "Bearer step-token")
        .containsEntry("idempotency-key", "key-1")
        .containsEntry("content-type", "application/json")
        .containsEntry("content-length", Integer.toString(body.length()));
    assertThat(received.length()).isEqualTo(body.length());
  }

  @Test
  void formOfTheConsoleKeepsItsBody() {
    send(
        request("/console/cases/1/take?page=2")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString("csrf=abc&reason=A%26B")));

    var received = CONSOLE.last();
    assertThat(received.query()).isEqualTo("page=2");
    // The body is passed on byte for byte.
    assertThat(received.digest())
        .isEqualTo(
            HexFormat.of()
                .formatHex(
                    Upstream.digest()
                        .digest("csrf=abc&reason=A%26B".getBytes(StandardCharsets.UTF_8))));
    assertThat(received.headers())
        .containsEntry("content-type", "application/x-www-form-urlencoded");
  }

  @Test
  @Tag("INPUT-12")
  void theGatewayParsesNoBodyAndTheServiceRefusesMalformedOne() {
    APP.status = 400;
    String malformed = "{\"version\":";

    var answer = post("/api/v1/applications", malformed);

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(APP.last().digest())
        .isEqualTo(
            HexFormat.of()
                .formatHex(Upstream.digest().digest(malformed.getBytes(StandardCharsets.UTF_8))));
  }

  @Test
  void queryArrivesWithTheSameMeaning() {
    get("/api/v1/applications?name=a+b&name=c%26d&empty=");

    assertThat(APP.last().query()).contains("name=a%20b", "name=c%26d", "empty=");
  }

  @Test
  @Tag("EXT-006")
  @Tag("ERR-001")
  void statusOfTheServiceIsPassedOnAndTheStepIsNotRepeated() {
    APP.status = 409;

    var answer = post("/api/v1/applications", "{}");

    assertThat(answer.statusCode()).isEqualTo(409);
    assertThat(APP.received).hasSize(1);
  }

  @Test
  @Tag("API-003")
  @Tag("CONFIG-02")
  @Tag("CONFIG-08")
  void nothingElseHasRoute() {
    String[] outside = {
      "/",
      "/v1/applications",
      "/api/v2/applications",
      "/api/v1x/applications",
      "/consoles",
      "/actuator/health",
      "/actuator/prometheus",
      "/v1/dead-letter-replays",
      "/swagger-ui.html",
      "/v3/api-docs"
    };
    for (String path : outside) {
      assertThat(get(path).statusCode()).as(path).isEqualTo(404);
    }
    assertThat(post("/v1/dead-letter-replays", "").statusCode()).isEqualTo(404);
    assertThat(APP.received).isEmpty();
    assertThat(CONSOLE.received).isEmpty();
  }

  @Test
  @Tag("CONFIG-03")
  void anotherOriginGetsNoPermission() {
    var answer =
        send(request("/api/v1/applications").header("Origin", "https://elsewhere.example").GET());

    assertThat(answer.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
  }
}
