package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Metrics and traces. */
class ObservabilityIT extends Stack {
  @Autowired MeterRegistry metrics;

  private double count(String name, String... tags) {
    var counter = metrics.find(name).tags(tags).counter();
    return counter == null ? 0 : counter.count();
  }

  private long requests(String outcome) {
    return metrics.find("http.server.requests").tag("outcome", outcome).timers().stream()
        .mapToLong(timer -> timer.count())
        .sum();
  }

  @Test
  @Tag("OBS-001")
  @Tag("OBS-002")
  @Tag("OBS-003")
  void requestsErrorsAndVersionsAreMeasured() {
    double versions = count("kbi.application.data.versions", "source", "customer");
    long served = requests("SUCCESS");
    long refused = requests("CLIENT_ERROR");

    withData();
    data(UUID.randomUUID());

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(count("kbi.application.data.versions", "source", "customer"))
              .isEqualTo(versions + 1);
          assertThat(requests("SUCCESS")).isGreaterThan(served);
          assertThat(requests("CLIENT_ERROR")).isGreaterThan(refused);
        });
  }

  @Test
  @Tag("OBS-004")
  @Tag("OBS-005")
  void traceOfTheRequestContinuesIntoItsEvent() throws Exception {
    UUID application = UUID.randomUUID();
    var request =
        HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + path(application, "consents")))
            .header("Authorization", "Bearer " + onboarding())
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", "traced")
            .header("traceparent", "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01")
            .POST(HttpRequest.BodyPublishers.ofString(consentBody(PROCESSING, "v1")))
            .build();

    var answer = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(answer.statusCode()).isEqualTo(201);
    var event = Events.JSON.readTree(outbox(application).getFirst());
    assertThat(event.get("traceparent").asString())
        .startsWith("00-0af7651916cd43dd8448eb211c80319c-");
  }
}
