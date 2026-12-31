package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

/** Time limits and the breaker of each owner (SAD-004 Failure handling). */
@TestPropertySource(properties = "bff.calls.breaker-open=1s")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class BreakerIT extends Stack {
  private static final String APPLICATION = "/v1/applications/" + ID;

  private HttpResponse<String> status() {
    return send(customer(APPLICATION).GET());
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void breakerOfOneOwnerOpensAndRecovers() {
    ONBOARDING.status = 500;
    for (int call = 0; call < 10; call++) {
      assertThat(status().statusCode()).isEqualTo(503);
    }

    var refused = status();

    assertThat(refused.statusCode()).isEqualTo(503);
    assertThat(ONBOARDING.received).hasSize(10);
    // Another owner is not affected.
    assertThat(
            send(customer(APPLICATION + "/messages/" + OTHER_ID + "/receipt")
                    .POST(HttpRequest.BodyPublishers.noBody()))
                .statusCode())
        .isEqualTo(200);
    ONBOARDING.status = 200;
    await().atMost(Duration.ofSeconds(10)).until(() -> status().statusCode() == 200);
  }

  @Test
  @Tag("RES-002")
  void answerBelow500IsNoFailure() {
    ONBOARDING.status = 404;
    for (int call = 0; call < 25; call++) {
      assertThat(status().statusCode()).isEqualTo(404);
    }
    assertThat(ONBOARDING.received).hasSize(25);
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  @Tag("ABUSE-06")
  void stepThatTakesTooLongIsAnsweredWith503() {
    ONBOARDING.delayMillis = 4000;
    long started = System.nanoTime();

    var answer = status();

    assertThat(answer.statusCode()).isEqualTo(503);
    assertThat(Duration.ofNanos(System.nanoTime() - started))
        .isBetween(Duration.ofMillis(1900), Duration.ofSeconds(4));
    assertThat(ONBOARDING.received).hasSize(1);
  }

  @Test
  @Tag("EXT-007")
  void fileHasLongerTimeThanStep() {
    DOCUMENT.delayMillis = 3000;

    var answer =
        send(
            customer(APPLICATION + "/files/" + OTHER_ID + "?kind=ID_FRONT")
                .header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[100_000])));

    assertThat(answer.statusCode()).isEqualTo(200);
  }
}
