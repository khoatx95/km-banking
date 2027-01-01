package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Metrics and traces. */
class ObservabilityIT extends Stack {
  @Autowired MeterRegistry metrics;

  private double count(String name) {
    var counter = metrics.find(name).counter();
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
  void requestsErrorsAndTheProofsAreMeasured() {
    final double requested = count("kbi.identity.codes.requested");
    final double limited = count("kbi.identity.codes.limited");
    final double tokens = count("kbi.identity.step.tokens");
    final double refused = count("kbi.identity.proofs.refused");
    final long served = requests("SUCCESS");
    final long rejected = requests("CLIENT_ERROR");
    Applicant applicant = applicant();
    for (int code = 0; code < 6; code++) {
      sendCode(applicant.number());
    }
    for (Phone phone : List.of(applicant.phone(), new Phone())) {
      var challenge = challenge(applicant.application()).json();
      stepToken(
          applicant.application(),
          challenge.get("challengeId").asString(),
          phone.sign(challenge.get("challenge").asString()));
    }

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(count("kbi.identity.codes.requested")).isEqualTo(requested + 5);
          assertThat(count("kbi.identity.codes.limited")).isEqualTo(limited + 2);
          assertThat(count("kbi.identity.step.tokens")).isEqualTo(tokens + 1);
          assertThat(count("kbi.identity.proofs.refused")).isEqualTo(refused + 1);
          assertThat(requests("SUCCESS")).isGreaterThan(served);
          assertThat(requests("CLIENT_ERROR")).isGreaterThan(rejected);
        });
  }

  @Test
  @Tag("OBS-004")
  @Tag("OBS-005")
  void traceOfTheRequestContinuesIntoItsEvent() throws IOException, InterruptedException {
    String number = newNumber();
    UUID subject = verified(number);
    UUID application = UUID.randomUUID();
    var request =
        HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + path(application, "device-binding")))
            .header("Authorization", "Bearer " + onboarding())
            .header("Content-Type", "application/json")
            .header("traceparent", "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01")
            .PUT(
                HttpRequest.BodyPublishers.ofString(
                    "{\"subjectId\":\""
                        + subject
                        + "\",\"deviceKey\":\""
                        + new Phone().deviceKey()
                        + "\"}"))
            .build();

    try (var client = HttpClient.newHttpClient()) {
      var answer = client.send(request, HttpResponse.BodyHandlers.ofString());

      assertThat(answer.statusCode()).isEqualTo(204);
    }
    var audit = Events.JSON.readTree(events(application, "identity.audit-recorded.v1").getFirst());
    assertThat(audit.get("traceparent").asString())
        .startsWith("00-0af7651916cd43dd8448eb211c80319c-");
    assertThat(Contracts.problems("asyncapi.yaml", "AuditRecorded", audit)).isEmpty();
  }
}
