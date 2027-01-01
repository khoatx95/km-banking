package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** What a caller cannot do: choose the destination, read what is not served, cross an origin. */
class SecurityIT extends Stack {
  // A token that an earlier test fetched would be used again, and none asked for.
  @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
  @Test
  @Tag("START-004")
  @Tag("EXT-003")
  @Tag("EXT-004")
  void theOwnTokenComesFromTheConfiguredEndpointForOneAudience() {
    send(
        request("/v1/applications/" + ID + "/challenges")
            .POST(HttpRequest.BodyPublishers.noBody()));

    var asked = KEYCLOAK.last();
    assertThat(asked.path()).isEqualTo("/token");
    assertThat(asked.digest())
        .isEqualTo(
            Upstream.hash(
                ("grant_type=client_credentials&client_id=bff"
                        + "&client_secret=test-only-secret&scope=aud-identity")
                    .getBytes(StandardCharsets.UTF_8)));
  }

  @Test
  @Tag("INPUT-11")
  void theRequestCannotChooseWhereItIsSent() throws IOException {
    var forwarded =
        send(
            customer("/v1/applications/" + ID)
                .header("X-Forwarded-Host", "attacker.example")
                .GET());
    var absolute =
        answerTo(
            "GET http://attacker.example/v1/applications/"
                + ID
                + " HTTP/1.1\r\nHost: attacker.example\r\nAuthorization: "
                + APP_TOKEN
                + "\r\nConnection: close\r\n\r\n");
    var query =
        send(
            customer("/v1/applications/" + ID + "/files/" + OTHER_ID + "?kind=ID_FRONT%26x%3D1")
                .header("Content-Type", "image/png")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[1])));

    assertThat(forwarded.statusCode()).isEqualTo(200);
    assertThat(absolute).startsWith("HTTP/1.1 200");
    assertThat(query.statusCode()).isEqualTo(400);
    assertThat(ONBOARDING.received).hasSize(2);
    assertThat(ONBOARDING.received)
        .allSatisfy(seen -> assertThat(seen.headers().get("host")).startsWith("localhost:"));
    assertThat(DOCUMENT.received).isEmpty();
  }

  @Test
  @Tag("CONFIG-02")
  @Tag("CONFIG-03")
  @Tag("CONFIG-04")
  void noDescriptionIsServedAndNoOriginIsAllowed() {
    for (String path : new String[] {"/v3/api-docs", "/swagger-ui.html", "/", "/error"}) {
      assertThat(send(request(path).GET()).statusCode()).as(path).isIn(404, 500);
    }
    var preflight =
        send(
            request("/v1/consent-texts")
                .header("Origin", "https://attacker.example")
                .header("Access-Control-Request-Method", "GET")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()));
    var crossed =
        send(request("/v1/consent-texts").header("Origin", "https://attacker.example").GET());
    var trace = send(request("/v1/consent-texts").method("TRACE", noBody()));

    assertThat(preflight.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    assertThat(crossed.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    assertThat(trace.statusCode()).isEqualTo(405);
  }

  @Test
  @Tag("INPUT-12")
  void brokenJsonIsForTheOwnerToRefuse() {
    ONBOARDING.status = 400;
    String broken = "{\"phoneNumber\":";

    var answer = send(json(request("/v1/phone-verifications"), "POST", broken));

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(ONBOARDING.last().digest())
        .isEqualTo(Upstream.hash(broken.getBytes(StandardCharsets.UTF_8)));
  }

  private static HttpRequest.BodyPublisher noBody() {
    return HttpRequest.BodyPublishers.noBody();
  }

  private String answerTo(String request) throws IOException {
    try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
      socket.setSoTimeout(10_000);
      socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
      socket.getOutputStream().flush();
      return new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII);
    }
  }
}
