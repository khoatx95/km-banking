package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Health, metrics, traces and logs; no log holds a cookie, a token or a value of a path. */
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityIT extends Stack {
  private static final String ID = "7f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";

  @Autowired MeterRegistry registry;

  @Test
  @Tag("OBS-008")
  @Tag("CONFIG-08")
  @Tag("AUTHZ-006")
  void onlyHealthIsServedAndReadinessKnowsTheDatabase() {
    assertThat(send(request("/actuator/health/readiness").GET()).body()).contains("UP");
    assertThat(send(request("/actuator/health/liveness").GET()).body()).contains("UP");
    for (String path : new String[] {"/actuator/env", "/actuator/metrics", "/actuator/beans"}) {
      assertThat(send(request(path).GET()).statusCode()).as(path).isIn(303, 403, 404);
    }
    assertThat(send(request("/console/signed-out").GET()).statusCode()).isEqualTo(200);
  }

  @Test
  @Tag("OBS-001")
  @Tag("OBS-002")
  @Tag("OBS-003")
  void requestsErrorsAndSignInsAreCounted() {
    signedIn("operator");
    var started = start();
    callback(started, "not-a-code");

    assertThat(registry.get("console.sign_ins").tag("result", "accepted").counter().count())
        .isPositive();
    assertThat(registry.get("console.sign_ins").tag("result", "sign_in").counter().count())
        .isPositive();
    assertThat(registry.get("http.server.requests").tag("status", "400").timers()).isNotEmpty();
    assertThat(registry.get("http.client.requests").meters()).isNotNull();
  }

  @Test
  @Tag("OBS-004")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsCarryTheTraceAndTheTokenAndTheirBodies() {
    REVIEW.responder = request -> Upstream.Reply.json(200, "{\"items\":[],\"nextCursor\":null}");
    Browser reviewer = signedIn("reviewer");
    reviewer.get("/console/cases");

    var listed = REVIEW.received.get(0);
    assertThat(listed.headers().get("authorization")).isEqualTo("Bearer token-for-review");
    assertThat(listed.headers()).containsKey("traceparent");
    assertThat(KEYCLOAK.server.to("/token"))
        .anySatisfy(request ->
            assertThat(FakeKeycloak.form(request.body()))
                .containsEntry("grant_type", "urn:ietf:params:oauth:grant-type:token-exchange")
                .containsEntry("audience", "review")
                .containsEntry("scope", "aud-review")
                .containsEntry("client_id", "console"));
  }

  @Test
  @Tag("OBS-006")
  @Tag("OBS-007")
  @Tag("DATA-02")
  @Tag("AUDIT-01")
  @Tag("AUDIT-02")
  @Tag("AUDIT-05")
  void refusalsAreLoggedWithoutSecretsOrValuesOfPaths(CapturedOutput output) {
    Browser operator = signedIn("operator");
    final String cookie = operator.cookie().split("=", 2)[1];
    var started = start();
    callback(started, "not-a-code");
    operator.get("/console/cases/" + ID);
    operator.get("/console/applications?cursor=value-of-a-query");

    assertThat(output.getAll())
        .contains("access denied", "subject-of-operator", "request method=GET")
        .contains("route=/console/applications", "\"traceId\"")
        .contains("sign-in refused")
        .as("a refused sign-in is visible")
        .doesNotContain(cookie, "token-for-", "eyJ", FakeKeycloak.SECRET, "value-of-a-query", ID);
  }
}
