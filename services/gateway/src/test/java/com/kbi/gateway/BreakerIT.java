package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.http.HttpRequest;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** Time limits and the breaker of each route (SAD-004 Failure handling). */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class BreakerIT extends Stack {
  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void breakerOfOneRouteOpensAndRecovers() {
    APP.status = 500;
    for (int call = 0; call < 10; call++) {
      assertThat(get("/api/v1/a").statusCode()).isEqualTo(500);
    }

    var refused = get("/api/v1/a");

    assertThat(refused.statusCode()).isEqualTo(503);
    assertThat(refused.headers().firstValue("Retry-After")).contains("5");
    assertThat(APP.received).hasSize(10);
    // The other route is not affected.
    assertThat(get("/console/a").statusCode()).isEqualTo(200);
    APP.status = 200;
    await().atMost(Duration.ofSeconds(10)).until(() -> get("/api/v1/a").statusCode() == 200);
  }

  @Test
  @Tag("RES-002")
  void answerBelow500IsNoFailure() {
    APP.status = 404;
    for (int call = 0; call < 25; call++) {
      assertThat(get("/api/v1/a").statusCode()).isEqualTo(404);
    }
    assertThat(APP.received).hasSize(25);
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  @Tag("ABUSE-06")
  void stepThatTakesTooLongIsAnsweredWith503() {
    APP.delayMillis = 4000;
    long started = System.nanoTime();

    var answer = get("/api/v1/a");

    assertThat(answer.statusCode()).isEqualTo(503);
    assertThat(Duration.ofNanos(System.nanoTime() - started))
        .isBetween(Duration.ofMillis(1900), Duration.ofSeconds(4));
    assertThat(APP.received).hasSize(1);
  }

  @Test
  @Tag("EXT-007")
  void fileHasLongerTimeThanStep() {
    APP.delayMillis = 3000;

    var answer =
        send(
            request("/api/v1/files")
                .header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[100_000])));

    assertThat(answer.statusCode()).isEqualTo(200);
  }

  @Test
  @Tag("EXT-008")
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void serviceThatGivesNoAnswerLeavesControlledOne() {
    APP.status = 0;

    var answer = post("/api/v1/applications", "{\"name\":\"not-for-the-answer\"}");

    assertThat(answer.statusCode()).isEqualTo(503);
    assertThat(answer.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/problem+json");
    assertThat(answer.body())
        .doesNotContain("not-for-the-answer")
        .doesNotContain("Exception")
        .doesNotContain("localhost")
        .doesNotContain("com.kbi");
  }
}
