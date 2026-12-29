package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.Testcontainers;

/** The signing results that a provider sends later. */
class CallbackIT extends Stack {
  private static final String PATH = "/v1/callbacks/e-signature";

  private String signing(UUID application) {
    var answer = call(SIGNING, application, "sign-" + UUID.randomUUID());
    assertThat(answer.status()).isEqualTo(200);
    return answer.json().get("providerReference").asString();
  }

  private static String body(String callbackId, String signing, String status) {
    return "{\"callbackId\":\""
        + callbackId
        + "\",\"signingReference\":\""
        + signing
        + "\",\"status\":\""
        + status
        + "\"}";
  }

  private int send(String body, String timestamp, String signature) {
    return send(port, body, timestamp, signature);
  }

  private static int send(int port, String body, String timestamp, String signature) {
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + PATH))
            .header("Content-Type", "application/json")
            .header("X-Provider-Timestamp", timestamp)
            .header("X-Provider-Signature", signature)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  private int signed(String body, String key) {
    String now = Long.toString(Instant.now().getEpochSecond());
    return send(body, now, sign(key, now, body));
  }

  private List<String> results(UUID application) {
    return outbox("integration", "integration.e-signature-completed.v1", application);
  }

  @Test
  @Tag("CONTRACT-005")
  @Tag("IDEM-002")
  @Tag("TX-001")
  void signedCallbackPublishesItsResultOnce() {
    UUID application = UUID.randomUUID();
    String body = body("cb-" + application, signing(application), "SIGNED");

    assertThat(signed(body, Settings.CALLBACK_KEY)).isEqualTo(204);
    assertThat(signed(body, Settings.CALLBACK_KEY)).isEqualTo(204);

    assertThat(results(application)).hasSize(1);
    var event = Events.JSON.readTree(results(application).getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "SigningCompleted", event)).isEmpty();
    assertThat(event.get("data").get("outcome").asString()).isEqualTo("SUCCEEDED");
    assertThat(audited(application))
        .containsExactly("provider-start-signing SUCCEEDED", "signing-completed SUCCEEDED");
    assertThat(rows("provider_operation", application)).isEqualTo(1);
  }

  @Test
  void callbackWithoutSignatureHeaderOrWithCookieIsRefused()
      throws IOException, InterruptedException {
    UUID application = UUID.randomUUID();
    String body = body("cb-" + application, signing(application), "SIGNED");
    String now = Long.toString(Instant.now().getEpochSecond());
    var unsigned =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + PATH))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
    try (HttpClient client = HttpClient.newHttpClient()) {
      var discard = HttpResponse.BodyHandlers.discarding();

      assertThat(client.send(unsigned.build(), discard).statusCode()).isEqualTo(401);
      var withCookie =
          unsigned
              .header("X-Provider-Timestamp", now)
              .header("X-Provider-Signature", sign(Settings.CALLBACK_KEY, now, body))
              .header("Cookie", "session=1")
              .build();
      assertThat(client.send(withCookie, discard).statusCode()).isEqualTo(401);
    }
    assertThat(results(application)).isEmpty();
  }

  @Test
  void theNextKeyIsAcceptedAndRefusedSigningIsDeclined() {
    UUID application = UUID.randomUUID();
    String body = body("cb-" + application, signing(application), "REFUSED");

    assertThat(signed(body, Settings.NEXT_CALLBACK_KEY)).isEqualTo(204);

    assertThat(results(application).getFirst()).contains("DECLINED");
  }

  @Test
  void forgedOldOrUnknownCallbacksChangeNothing() {
    UUID application = UUID.randomUUID();
    String signing = signing(application);
    String body = body("cb-" + application, signing, "SIGNED");
    String now = Long.toString(Instant.now().getEpochSecond());
    String old = Long.toString(Instant.now().minusSeconds(360).getEpochSecond());

    assertThat(send(body, now, sign("another-key", now, body))).isEqualTo(401);
    assertThat(send(body + " ", now, sign(Settings.CALLBACK_KEY, now, body))).isEqualTo(401);
    assertThat(send(body, old, sign(Settings.CALLBACK_KEY, old, body))).isEqualTo(401);
    assertThat(send(body, "soon", sign(Settings.CALLBACK_KEY, now, body))).isEqualTo(401);
    assertThat(send(body, now, "abc")).isEqualTo(401);
    assertThat(signed("not json", Settings.CALLBACK_KEY)).isEqualTo(400);
    assertThat(signed(body("cb", signing, "MAYBE"), Settings.CALLBACK_KEY)).isEqualTo(400);
    assertThat(signed(body("cb-x", "SIG-unknown", "SIGNED"), Settings.CALLBACK_KEY)).isEqualTo(404);
    assertThat(results(application)).isEmpty();
  }

  @Test
  @Tag("INPUT-06")
  void sqlInTheValuesOfSignedCallbackChangesNothing() {
    UUID application = UUID.randomUUID();
    String signing = signing(application);

    assertThat(
            signed(
                body("cb'; drop table provider_callback; --", "' or '1'='1", "SIGNED"),
                Settings.CALLBACK_KEY))
        .isIn(400, 404);

    assertThat(signed(body("cb-" + application, signing, "SIGNED"), Settings.CALLBACK_KEY))
        .isEqualTo(204);
    assertThat(results(application)).hasSize(1);
  }

  @Test
  @Tag("RES-010")
  @Tag("ABUSE-01")
  void tooManyCallbacksAreRefused() {
    var settings = Instances.settings("integration_callbacks");
    settings.put("integration.callback.rate-per-second", "1");
    try (var instance = Instances.start(settings)) {
      int other = Instances.port(instance);
      List<Integer> statuses =
          java.util.stream.IntStream.range(0, 5)
              .mapToObj(i -> send(other, "{}", "0", "0"))
              .toList();

      assertThat(statuses).contains(429);
    }
  }

  @Test
  void signedResultOfTheSimulatorIsAccepted() throws IOException {
    int free;
    try (var socket = new ServerSocket(0)) {
      free = socket.getLocalPort();
    }
    Testcontainers.exposeHostPorts(free);
    try (var simulator =
        Simulator.start(
            Map.of(
                "SIMULATOR_CALLBACK_URL",
                "http://host.testcontainers.internal:" + free + PATH,
                "SIMULATOR_CALLBACK_KEY",
                Settings.CALLBACK_KEY))) {
      var settings = Instances.settings("integration_simulated");
      settings.put("server.port", Integer.toString(free));
      settings.put(
          "integration.adapters.e-signature.url", Simulator.url(simulator) + "/e-signature");
      try (var instance = Instances.start(settings)) {
        var api = new Api(Instances.port(instance));
        UUID application = UUID.randomUUID();
        var answer =
            api.post(SIGNING.path(), token("document"), SIGNING.body(application, "sim-" + free));
        assertThat(answer.status()).isEqualTo(200);

        await()
            .atMost(Duration.ofSeconds(30))
            .until(() ->
                !outbox(
                        "integration_simulated",
                        "integration.e-signature-completed.v1",
                        application)
                    .isEmpty());
      }
    }
  }
}
