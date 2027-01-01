package com.kbi.onboarding;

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
  void requestsErrorsAndTheWorkflowAreMeasured() {
    final double started = count("kbi.onboarding.applications.started");
    final double completed = count("kbi.onboarding.applications.finished", "status", "completed");
    final long served = requests("SUCCESS");
    final long refused = requests("CLIENT_ERROR");

    completed();
    api().get(path(UUID.randomUUID(), ""), null);
    step(UUID.randomUUID(), "cancellations", "k", "");
    UUID waiting = provisioning();
    timePasses(waiting);

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> {
          assertThat(count("kbi.onboarding.applications.started")).isEqualTo(started + 2);
          assertThat(count("kbi.onboarding.applications.finished", "status", "completed"))
              .isEqualTo(completed + 1);
          assertThat(count("kbi.onboarding.steps.timeouts", "step", "provisioning")).isPositive();
          assertThat(metrics.find("kbi.onboarding.steps.duration").tag("step", "ekyc").timer())
              .isNotNull();
          assertThat(metrics.find("kbi.onboarding.recovery.waiting").gauge().value()).isPositive();
          assertThat(requests("SUCCESS")).isGreaterThan(served);
          assertThat(requests("CLIENT_ERROR")).isGreaterThan(refused);
        });
  }

  @Test
  @Tag("OBS-004")
  @Tag("OBS-005")
  void traceOfTheRequestContinuesIntoItsEventsAndCalls() throws IOException, InterruptedException {
    UUID application = ready();
    var request =
        HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + path(application, "submissions")))
            .header("Authorization", "Bearer " + customer(application))
            .header("Idempotency-Key", "traced")
            .header("traceparent", "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01")
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();

    var answer = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(answer.statusCode()).isEqualTo(200);
    var command =
        Events.JSON.readTree(events(application, "onboarding.ekyc-requested.v1").getFirst());
    assertThat(command.get("traceparent").asString())
        .startsWith("00-0af7651916cd43dd8448eb211c80319c-");
    assertThat(command.get("data").propertyNames()).containsExactly("commandId");
    assertThat(Contracts.problems("asyncapi.yaml", "EkycRequested", command)).isEmpty();
  }

  @Test
  void everyCommandFollowsItsContractAndCarriesNoPersonalData() {
    UUID application = completed();

    Map.of(
            "ekyc-requested", "EkycRequested",
            "phone-owner-requested", "PhoneOwnerRequested",
            "screening-requested", "ScreeningRequested",
            "decision-requested", "DecisionRequested",
            "signing-requested", "SigningRequested",
            "provisioning-requested", "ProvisioningRequested")
        .forEach((topic, schema) -> {
          var event =
              Events.JSON.readTree(events(application, "onboarding." + topic + ".v1").getFirst());
          assertThat(Contracts.problems("asyncapi.yaml", schema, event)).as(topic).isEmpty();
        });
    assertThat(events(application, "onboarding.status-changed.v1"))
        .allMatch(event ->
            Contracts.problems("asyncapi.yaml", "StatusChanged", Events.JSON.readTree(event))
                .isEmpty());
  }
}
