package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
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
    // A try that an earlier test left planned can come due here, and would be counted as well.
    owner()
        .sql("update delivery_attempt set due_at = now() + interval '1 day' where state = 'DUE'")
        .update();
    final double tries = counted("kbi.notification.tries");
    final long served = requests("SUCCESS");
    final long rejected = requests("CLIENT_ERROR");

    changes(applicant().application(), "SIGNING_PENDING");
    dispatch();
    api().post("/v1/dead-letter-replays", operator(), "");
    api().post("/v1/dead-letter-replays", null, "");

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          // The push is tried at once; the SMS is not due yet.
          assertThat(counted("kbi.notification.tries")).isEqualTo(tries + 1);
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
                    "select payload from outbox_event where topic ="
                        + " 'notification.audit-recorded.v1' and payload like"
                        + " '%0af7651916cd43dd8448eb211c80319c%' limit 1")
                .query(String.class)
                .single());
    assertThat(audit.get("traceparent").asString())
        .startsWith("00-0af7651916cd43dd8448eb211c80319c-");
    assertThat(Contracts.problems("asyncapi.yaml", "AuditRecorded", audit)).isEmpty();
  }
}
