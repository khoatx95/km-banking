package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** A slow, broken or unknown service does not take the console with it (SAD-004 Failures). */
// The tests here leave failures in the breakers, which the next class must not find.
@DirtiesContext
class ResilienceIT extends Stack {
  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  @Tag("ABUSE-06")
  void serviceThatDoesNotAnswerIsGivenUpAfterItsTimeLimit() {
    Browser operator = signedIn("operator");
    ONBOARDING.delayMillis = 5000;
    long started = System.nanoTime();

    var answer = operator.get("/console/applications");

    assertThat(answer.statusCode()).isEqualTo(503);
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));
    ONBOARDING.delayMillis = 0;
  }

  @Test
  @Tag("EXT-006")
  @Tag("EXT-008")
  @Tag("ERR-005")
  @Tag("RESOURCE-007")
  void anAnswerWithoutSenseIsUnavailableAndShowsNothingOfIt() {
    Browser operator = signedIn("operator");
    for (Upstream.Reply reply :
        new Upstream.Reply[] {
          Upstream.Reply.json(200, "<html>not-json"),
          Upstream.Reply.json(200, "{\"items\":\"not-a-list\"}"),
          Upstream.Reply.json(418, "{\"detail\":\"secret-of-onboarding\"}"),
          Upstream.Reply.json(0, "")
        }) {
      ONBOARDING.responder = request -> reply;

      var answer = operator.get("/console/applications");

      assertThat(answer.statusCode()).isEqualTo(503);
      assertThat(answer.body()).doesNotContain("secret-of-onboarding", "not-json", "Exception");
    }
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
  void theBreakerStopsCallsToFailingServiceAndTriesAgainLater() {
    Browser operator = signedIn("operator");
    ONBOARDING.responder = request -> Upstream.Reply.json(500, "{}");
    for (int call = 0; call < 12; call++) {
      operator.get("/console/applications");
    }
    int reached = ONBOARDING.received.size();

    operator.get("/console/applications");

    assertThat(reached).isEqualTo(10);
    assertThat(ONBOARDING.received).hasSize(reached);
    ONBOARDING.responder = request -> Upstream.Reply.json(200, "{\"items\":[]}");
    await()
        .pollDelay(Duration.ofSeconds(10))
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(
            () -> assertThat(operator.get("/console/applications").statusCode()).isEqualTo(200));
  }

  // Calls at the same time in an earlier test leave more than one connection to choose from.
  @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
  @Test
  @Tag("RESOURCE-003")
  void theConnectionToServiceIsUsedAgain() {
    ONBOARDING.responder = request -> Upstream.Reply.json(200, "{\"items\":[]}");
    Browser operator = signedIn("operator");
    ONBOARDING.peers.clear();

    for (int call = 0; call < 5; call++) {
      operator.get("/console/applications");
    }

    assertThat(ONBOARDING.peers).hasSize(1);
  }
}
