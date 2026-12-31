package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Metrics, logs and health. */
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityIT extends Stack {
  @Autowired MeterRegistry metrics;

  private long requests(String status) {
    return metrics.find("http.server.requests").tag("status", status).timers().stream()
        .mapToLong(timer -> timer.count())
        .sum();
  }

  private double rejections(String reason) {
    var counter = metrics.find("kbi.gateway.rejections").tag("reason", reason).counter();
    return counter == null ? 0 : counter.count();
  }

  @Test
  @Tag("OBS-001")
  @Tag("OBS-002")
  @Tag("OBS-003")
  void requestsAndRefusalsAreMeasured() {
    final long served = requests("200");
    final long refused = requests("400");
    final double paths = rejections("path");

    get("/api/v1/a");
    get("/api/v1/a;b");

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(requests("200")).isEqualTo(served + 1);
          assertThat(requests("400")).isEqualTo(refused + 1);
          assertThat(rejections("path")).isEqualTo(paths + 1);
        });
  }

  @Test
  @Tag("OBS-006")
  @Tag("OBS-007")
  void theLogNamesRouteAndStatusAndNothingOfTheRequest(CapturedOutput output) {
    send(
        request("/api/v1/applications/secret-id?phone=0901234567")
            .header("Authorization", "Bearer secret-token")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"otp\":\"424242\"}")));

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> assertThat(output).contains("route=/api/v1/** status=200"));
    assertThat(output.toString())
        .contains("method=POST")
        .contains("\"trace")
        .doesNotContain("secret-id")
        .doesNotContain("0901234567")
        .doesNotContain("secret-token")
        .doesNotContain("424242");
  }

  @Test
  @Tag("OBS-008")
  @Tag("CONFIG-01")
  void healthAnswersOnItsOwnPortOnly() {
    var health =
        send(
            HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + managementPort + "/actuator/health/readiness"))
                .GET());
    var environment =
        send(
            HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + managementPort + "/actuator/env"))
                .GET());

    assertThat(health.statusCode()).isEqualTo(200);
    assertThat(health.body()).contains("UP");
    assertThat(environment.statusCode()).isEqualTo(404);
    assertThat(get("/actuator/health/readiness").statusCode()).isEqualTo(404);
  }
}
