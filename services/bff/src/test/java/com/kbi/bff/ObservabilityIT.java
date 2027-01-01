package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Metrics, traces, logs and health. */
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityIT extends Stack {
  @Autowired MeterRegistry metrics;

  private long count(String meter, String status) {
    return metrics.find(meter).tag("status", status).timers().stream()
        .mapToLong(timer -> timer.count())
        .sum();
  }

  @Test
  @Tag("OBS-001")
  @Tag("OBS-002")
  void requestsAndTheCallsToOwnersAreMeasuredWithoutIdentifiers() {
    final long served = count("http.server.requests", "200");
    final long called = count("http.client.requests", "503");

    send(request("/v1/consent-texts").GET());
    ONBOARDING.status = 503;
    send(customer("/v1/applications/" + ID).GET());

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(count("http.server.requests", "200")).isEqualTo(served + 1);
          assertThat(count("http.client.requests", "503")).isEqualTo(called + 1);
        });
    assertThat(metrics.getMeters())
        .flatExtracting(meter -> meter.getId().getTags())
        .noneMatch(tag -> tag.getValue().contains(ID));
  }

  @Test
  @Tag("OBS-004")
  void theTraceGoesOnToTheOwner() {
    String trace = "4bf92f3577b34da6a3ce929d0e0e4736";

    send(
        customer("/v1/applications/" + ID)
            .header("traceparent", "00-" + trace + "-00f067aa0ba902b7-01")
            .GET());

    assertThat(ONBOARDING.last().headers().get("traceparent")).contains(trace);
  }

  @Test
  @Tag("OBS-006")
  @Tag("OBS-007")
  @Tag("ERR-005")
  void theLogNamesRouteAndStatusAndNothingOfTheRequest(CapturedOutput output) {
    ONBOARDING.answer = "{\"name\":\"Nguyen Van Secret\"}".getBytes(StandardCharsets.UTF_8);

    send(json(request("/v1/phone-verifications"), "POST", "{\"phoneNumber\":\"+84901234567\"}"));
    send(customer("/v1/applications/" + ID).GET());

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(
            () -> assertThat(output).contains("route=/v1/applications/{applicationId} status=200"));
    assertThat(output.toString())
        .contains("\"trace")
        .doesNotContain(ID)
        .doesNotContain("+84901234567")
        .doesNotContain("step-token-of-the-app")
        .doesNotContain("own-token-of-bff")
        .doesNotContain("test-only-secret")
        .doesNotContain("Nguyen Van Secret");
  }

  @Test
  @Tag("OBS-008")
  @Tag("CONFIG-01")
  void onlyHealthIsExposed() {
    var health = send(request("/actuator/health/readiness").GET());

    assertThat(health.statusCode()).isEqualTo(200);
    assertThat(health.body()).contains("UP");
    assertThat(send(request("/actuator/env").GET()).statusCode()).isEqualTo(404);
    assertThat(send(request("/actuator/metrics").GET()).statusCode()).isEqualTo(404);
  }
}
