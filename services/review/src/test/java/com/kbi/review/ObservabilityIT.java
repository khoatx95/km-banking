package com.kbi.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Metrics and traces. */
class ObservabilityIT extends Stack {
  @Autowired MeterRegistry metrics;

  @AfterEach
  void repair() {
    others().reset();
  }

  private double counted(String name) {
    return metrics.find(name).counters().stream().mapToDouble(counter -> counter.count()).sum();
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
    final double opened = counted("kbi.review.cases.opened");
    final double decided = counted("kbi.review.cases.decided");
    final long served = requests("SUCCESS");
    final long rejected = requests("CLIENT_ERROR");

    Applicant applicant = applicant();
    String caseId = open(applicant);
    approve(caseId, applicant.application());
    api().get("/v1/cases/" + UUID.randomUUID(), rita());

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(counted("kbi.review.cases.opened")).isEqualTo(opened + 1);
          assertThat(counted("kbi.review.cases.decided")).isEqualTo(decided + 1);
          assertThat(requests("SUCCESS")).isGreaterThan(served);
          assertThat(requests("CLIENT_ERROR")).isGreaterThan(rejected);
        });
  }

  @Test
  @Tag("OBS-004")
  @Tag("OBS-005")
  void traceOfTheRequestContinuesIntoItsEvent() throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/dead-letter-replays"))
            .header("Authorization", "Bearer " + operator())
            .header("traceparent", "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01")
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();

    try (var client = HttpClient.newHttpClient()) {
      var answer = client.send(request, HttpResponse.BodyHandlers.ofString());

      assertThat(answer.statusCode()).isEqualTo(202);
    }
    var audit =
        Events.JSON.readTree(
            owner()
                .sql(
                    "select payload from outbox_event where topic = 'review.audit-recorded.v1'"
                        + " and payload like '%0af7651916cd43dd8448eb211c80319c%' limit 1")
                .query(String.class)
                .single());
    assertThat(audit.get("traceparent").asString())
        .startsWith("00-0af7651916cd43dd8448eb211c80319c-");
    assertThat(Contracts.problems("asyncapi.yaml", "AuditRecorded", audit)).isEmpty();
  }
}
