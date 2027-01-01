package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** How long a session lasts and what its end does (PRD-004 FR-013, DEC-039 Q5, AC-013). */
class SessionIT extends Stack {
  @BeforeEach
  void noApplications() {
    ONBOARDING.responder = request -> Upstream.Reply.json(200, "{\"items\":[]}");
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void afterFifteenMinutesWithoutRequestTheSessionEnds() {
    Browser operator = signedIn("operator");
    CLOCK.forward(Duration.ofMinutes(14));
    assertThat(operator.get("/console").statusCode()).isEqualTo(200);
    CLOCK.forward(Duration.ofMinutes(15));

    HttpResponse<String> answer = operator.get("/console");

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(answer.headers().firstValue("Location")).contains("/console/sign-in");
    assertThat(sessionRows()).isZero();
    assertThat(KEYCLOAK.ended).hasSize(1);
  }

  @Test
  void afterEightHoursTheSessionEndsEvenWithRequests() {
    Browser operator = signedIn("operator");
    for (int quarter = 0; quarter < 47; quarter++) {
      CLOCK.forward(Duration.ofMinutes(10));
      assertThat(operator.get("/console").statusCode()).isEqualTo(200);
    }
    CLOCK.forward(Duration.ofMinutes(11));

    assertThat(operator.get("/console").statusCode()).isEqualTo(303);
    assertThat(sessionRows()).isZero();
  }

  @Test
  @Tag("AUTHN-008")
  @Tag("AUTHN-08")
  @Tag("CONFIG-09")
  void signingOutEndsTheSessionHereAndAtKeycloak() {
    Browser operator = signedIn("operator");

    var answer = operator.submit("/console", "/console/sign-out", "");

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(answer.headers().firstValue("Location")).contains("/console/signed-out");
    assertThat(answer.headers().firstValue("Clear-Site-Data")).contains("\"cache\", \"storage\"");
    assertThat(answer.headers().allValues("Set-Cookie"))
        .anyMatch(cookie -> cookie.startsWith("__Host-console=;") && cookie.contains("Max-Age=0"));
    assertThat(sessionRows()).isZero();
    assertThat(KEYCLOAK.ended).hasSize(1);
    assertThat(operator.get("/console").statusCode()).isEqualTo(303);
  }

  @Test
  @Tag("AUTHN-007")
  @Tag("CON-001")
  @Tag("CON-005")
  @Tag("CON-007")
  void tokenThatRunsOutIsRenewedOnceForRequestsAtOnce() {
    KEYCLOAK.accessSeconds = 5;
    Browser operator = signedIn("operator");
    KEYCLOAK.accessSeconds = 300;
    KEYCLOAK.server.received.clear();

    var requests =
        IntStream.range(0, 4)
            .mapToObj(number ->
                CompletableFuture.supplyAsync(() -> operator.get("/console/applications")))
            .toList();

    assertThat(requests).allSatisfy(one -> assertThat(one.join().statusCode()).isEqualTo(200));
    assertThat(KEYCLOAK.server.to("/token"))
        .filteredOn(request -> request.body().contains("grant_type=refresh_token"))
        .hasSize(1);
  }

  @Test
  void sessionThatKeycloakEndedEndsHereToo() {
    KEYCLOAK.accessSeconds = 5;
    Browser operator = signedIn("operator");
    KEYCLOAK.sessions.clear();

    var answer = operator.get("/console/applications");

    assertThat(answer.statusCode()).isEqualTo(401);
    assertThat(sessionRows()).isZero();
  }

  @Test
  void theJobRemovesEndedSessionsAndSignIns() {
    signedIn("operator");
    start();
    CLOCK.forward(Duration.ofMinutes(16));

    cleanUp.removeEnded();

    assertThat(sessionRows()).isZero();
    assertThat(database.sql("select count(*) from sign_in_attempt").query(Integer.class).single())
        .isZero();
  }

  @org.springframework.beans.factory.annotation.Autowired
  com.kbi.console.application.port.in.CleanUpUseCase cleanUp;
}
