package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Metrics and traces. */
class ObservabilityIT extends Stack {
  @Autowired MeterRegistry metrics;

  private double count(String name, String tag, String value) {
    var counter = metrics.find(name).tag(tag, value).counter();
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
  void requestsErrorsAndResultsAreMeasured() {
    final double selfies = count("kbi.document.files", "kind", "selfie");
    final double reads = count("kbi.document.reads", "reader", "ekyc");
    final long served = requests("SUCCESS");
    final long rejected = requests("CLIENT_ERROR");
    UUID application = applicant();

    UUID file = stored(application, "SELFIE", jpeg());
    api().download(content(grant(ekyc(), application, file, "ekyc")), ekyc());
    askGrant(ekyc(), application, UUID.randomUUID(), "ekyc");

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(count("kbi.document.files", "kind", "selfie")).isEqualTo(selfies + 1);
          assertThat(count("kbi.document.reads", "reader", "ekyc")).isEqualTo(reads + 1);
          assertThat(requests("SUCCESS")).isGreaterThan(served);
          assertThat(requests("CLIENT_ERROR")).isGreaterThan(rejected);
        });
  }

  @Test
  @Tag("OBS-004")
  @Tag("OBS-005")
  void traceOfTheRequestContinuesIntoItsEvent() throws IOException, InterruptedException {
    UUID application = applicant();
    UUID file = stored(application, "SELFIE", jpeg());
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/read-grants"))
            .header("Authorization", "Bearer " + ekyc())
            .header("Content-Type", "application/json")
            .header("traceparent", "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    Events.JSON.writeValueAsString(
                        Map.of(
                            "applicationId",
                            application,
                            "fileId",
                            file,
                            "reader",
                            "ekyc",
                            "purpose",
                            "trace-test"))))
            .build();

    try (var client = HttpClient.newHttpClient()) {
      assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
          .isEqualTo(201);
    }
    var audit = Events.JSON.readTree(events(application, "document.audit-recorded.v1").getLast());
    assertThat(audit.get("traceparent").asString())
        .startsWith("00-0af7651916cd43dd8448eb211c80319c-");
    assertThat(Contracts.problems("asyncapi.yaml", "AuditRecorded", audit)).isEmpty();
  }
}
