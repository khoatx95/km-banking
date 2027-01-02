package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A file passes to document with its length and is kept nowhere (FR-007, AC-007). */
class UploadIT extends Stack {
  private static final String FILE =
      "/v1/applications/" + ID + "/files/" + OTHER_ID + "?kind=ID_FRONT";

  private static byte[] file(int size) {
    byte[] content = new byte[size];
    new Random(size).nextBytes(content);
    return content;
  }

  @Test
  @Tag("EXT-004")
  @Tag("RESOURCE-003")
  void tenMebibytesArriveWithTheirLengthAndContent() {
    byte[] content = file(10 * 1024 * 1024);

    var answer =
        send(
            customer(FILE)
                .header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(content)));

    assertThat(answer.statusCode()).isEqualTo(200);
    var seen = DOCUMENT.last();
    assertThat(seen.method()).isEqualTo("PUT");
    assertThat(seen.path()).isEqualTo("/v1/applications/" + ID + "/files/" + OTHER_ID);
    assertThat(seen.query()).isEqualTo("kind=ID_FRONT");
    assertThat(seen.headers().get("content-type")).isEqualTo("image/jpeg");
    assertThat(seen.headers().get("content-length")).isEqualTo(String.valueOf(content.length));
    assertThat(seen.digest()).isEqualTo(Upstream.hash(content));
  }

  @Test
  @Tag("INPUT-02")
  @Tag("INPUT-04")
  @Tag("API-002")
  void bodyWithoutLengthOrTooLargeIsRefused() throws IOException {
    var chunked =
        send(
            customer(FILE)
                .header("Content-Type", "image/jpeg")
                .PUT(
                    HttpRequest.BodyPublishers.ofInputStream(
                        () -> new ByteArrayInputStream(new byte[10]))));
    var none = send(customer(FILE).header("Content-Type", "image/jpeg").PUT(noBody()));
    String large = head("PUT", FILE, "image/jpeg", 10_551_297);
    String largeStep = head("POST", "/v1/phone-verifications", "application/json", 65_537);

    assertThat(chunked.statusCode()).isEqualTo(411);
    assertThat(none.statusCode()).isEqualTo(411);
    assertThat(answerTo(large)).startsWith("HTTP/1.1 413");
    assertThat(answerTo(largeStep)).startsWith("HTTP/1.1 413");
    assertThat(DOCUMENT.received).isEmpty();
    assertThat(ONBOARDING.received).isEmpty();
  }

  @Test
  @Tag("ERR-002")
  @Tag("INPUT-04")
  @Tag("REGR-03")
  void refusalOfWholeUploadReachesTheCallerThatStillSends() throws IOException {
    int tenMebibytes = 10 * 1024 * 1024;
    String noToken = head("PUT", FILE, "image/jpeg", tenMebibytes).replace(APP_TOKEN, "");

    assertThat(answerTo(noToken, file(tenMebibytes))).startsWith("HTTP/1.1 401");
    assertThat(answerTo(head("PUT", FILE, "image/jpeg", 10_551_297), file(10_551_297)))
        .startsWith("HTTP/1.1 413");
    assertThat(DOCUMENT.received).isEmpty();
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-09")
  void onlyKnownContentTypesAndKindsAreTaken() {
    var pdf = put("application/pdf", FILE);
    var kind = put("image/png", FILE.replace("ID_FRONT", "../x"));
    var noKind = put("image/png", "/v1/applications/" + ID + "/files/" + OTHER_ID);
    var id = put("image/png", "/v1/applications/" + ID + "/files/..%2f..?kind=ID_FRONT");

    assertThat(pdf).isEqualTo(415);
    assertThat(kind).isEqualTo(400);
    assertThat(noKind).isEqualTo(400);
    assertThat(id).isEqualTo(400);
    assertThat(DOCUMENT.received).isEmpty();
  }

  @Test
  @Tag("RESOURCE-007")
  @Tag("ERR-003")
  void uploadThatStopsHalfWayLeavesNothingAndDoesNotCountAgainstDocument() throws IOException {
    for (int stopped = 0; stopped < 12; stopped++) {
      try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
        OutputStream out = socket.getOutputStream();
        out.write(head("PUT", FILE, "image/jpeg", 100_000).getBytes(StandardCharsets.US_ASCII));
        out.write(new byte[1000]);
        out.flush();
      }
    }

    // Twelve broken uploads would have opened the breaker, had they counted as document's.
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(put("image/png", FILE)).isEqualTo(200));
    assertThat(DOCUMENT.received).allMatch(seen -> seen.length() == 1);
  }

  private int put(String type, String path) {
    return send(customer(path)
            .header("Content-Type", type)
            .PUT(HttpRequest.BodyPublishers.ofByteArray(new byte[1])))
        .statusCode();
  }

  private static String head(String method, String path, String type, int length) {
    return method
        + " "
        + path
        + " HTTP/1.1\r\nHost: localhost\r\nAuthorization: "
        + APP_TOKEN
        + "\r\nContent-Type: "
        + type
        + "\r\nContent-Length: "
        + length
        + "\r\nConnection: close\r\n\r\n";
  }

  private String answerTo(String head) throws IOException {
    return answerTo(head, new byte[0]);
  }

  private String answerTo(String head, byte[] body) throws IOException {
    try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
      socket.setSoTimeout(10_000);
      socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
      socket.getOutputStream().write(body);
      socket.getOutputStream().flush();
      return new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII);
    }
  }

  private static HttpRequest.BodyPublisher noBody() {
    return HttpRequest.BodyPublishers.noBody();
  }
}
