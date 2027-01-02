package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Paths and bodies that are refused before a route, and a large body that is passed on. */
class RequestIT extends Stack {
  private static final int TEN_MEBIBYTES = 10 * 1024 * 1024;

  /** Sends the bytes as they are and returns the first line of the answer. */
  private String raw(String head) throws IOException {
    return raw(head, new byte[0]);
  }

  private String raw(String head, byte[] body) throws IOException {
    try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
      socket.setSoTimeout(10_000);
      socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
      socket.getOutputStream().write(body);
      socket.getOutputStream().flush();
      return new BufferedReader(
              new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))
          .readLine();
    }
  }

  @Test
  @Tag("INPUT-09")
  @Tag("INPUT-01")
  void pathThatCouldBeReadTwoWaysIsRefused() throws IOException {
    String[] paths = {
      "/api/v1/../actuator/health",
      "/api/v1/%2e%2e/applications",
      "/api/v1/.%2E/applications",
      "/api/v1/./applications",
      "/api/v1/a%2Fb",
      "/api/v1/a%5Cb",
      "/api/v1/a;x=1/b",
      "/api/v1//applications",
      "/console/..",
      "/api/v1/%zz",
      "/api/v1/a?name=%zz"
    };
    for (String path : paths) {
      assertThat(raw("GET " + path + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"))
          .as(path)
          .startsWith("HTTP/1.1 400");
    }
    assertThat(APP.received).isEmpty();
    assertThat(CONSOLE.received).isEmpty();
  }

  @Test
  @Tag("INPUT-03")
  void headersThatAreNoNumberOrNoRequestAreRefused() throws IOException {
    String length =
        raw(
            String.join(
                "\r\n",
                "PUT /api/v1/files HTTP/1.1",
                "Host: localhost",
                "Content-Length: ten",
                "Connection: close",
                "",
                ""));

    assertThat(length).startsWith("HTTP/1.1 400");
    assertThat(APP.received).isEmpty();
  }

  @Test
  @Tag("INPUT-11")
  void theRequestCannotChooseWhereItIsSent() throws IOException {
    String answer =
        raw(
            String.join(
                "\r\n",
                "GET http://elsewhere.invalid/api/v1/a HTTP/1.1",
                "Host: elsewhere.invalid",
                "Connection: close",
                "",
                ""));

    assertThat(answer).startsWith("HTTP/1.1 200");
    assertThat(APP.last().path()).isEqualTo("/v1/a");
    assertThat(APP.last().headers().get("host")).startsWith("localhost:");
  }

  @Test
  @Tag("API-005")
  @Tag("CONFIG-04")
  void theTraceMethodIsNotServed() throws IOException {
    String answer =
        raw(
            String.join(
                "\r\n",
                "TRACE /api/v1/a HTTP/1.1",
                "Host: localhost",
                "Connection: close",
                "",
                ""));

    assertThat(answer).startsWith("HTTP/1.1 405");
    assertThat(APP.received).isEmpty();
  }

  @Test
  @Tag("INPUT-02")
  @Tag("INPUT-04")
  void bodyWithoutLengthOrTooLargeIsRefused() throws IOException {
    var chunked =
        send(
            request("/api/v1/files")
                .header("Content-Type", "image/jpeg")
                .PUT(
                    HttpRequest.BodyPublishers.ofInputStream(
                        () -> new java.io.ByteArrayInputStream(new byte[10]))));
    String large =
        raw(
            String.join(
                "\r\n",
                "PUT /api/v1/files HTTP/1.1",
                "Host: localhost",
                "Content-Type: image/jpeg",
                "Content-Length: 11000000",
                "Connection: close",
                "",
                ""));

    assertThat(chunked.statusCode()).isEqualTo(411);
    assertThat(large).startsWith("HTTP/1.1 413");
    assertThat(APP.received).isEmpty();
  }

  @Test
  @Tag("ERR-002")
  @Tag("INPUT-04")
  @Tag("REGR-03")
  void refusalOfWholeUploadReachesTheCallerThatStillSends() throws IOException {
    String head =
        String.join(
            "\r\n",
            "PUT /api/v1/applications/abc/files/1 HTTP/1.1",
            "Host: localhost",
            "Content-Type: image/jpeg",
            "Content-Length: 10551297",
            "Connection: close",
            "",
            "");

    assertThat(raw(head, new byte[10_551_297])).startsWith("HTTP/1.1 413");
    assertThat(APP.received).isEmpty();
  }

  @Test
  @Tag("EXT-004")
  @Tag("RESOURCE-003")
  void tenMebibytesArriveWithTheirLengthAndContent() {
    byte[] file = new byte[TEN_MEBIBYTES];
    new Random(7).nextBytes(file);

    var answer =
        send(
            request("/api/v1/applications/abc/files/1")
                .header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(file)));

    assertThat(answer.statusCode()).isEqualTo(200);
    var received = APP.last();
    assertThat(received.length()).isEqualTo(TEN_MEBIBYTES);
    assertThat(received.digest())
        .isEqualTo(HexFormat.of().formatHex(Upstream.digest().digest(file)));
    assertThat(received.headers())
        .containsEntry("content-length", Integer.toString(TEN_MEBIBYTES))
        .doesNotContainKey("transfer-encoding");
  }

  @Test
  void bodyIsPassedOnWhileItArrives() throws IOException {
    int length = 4 * 1024 * 1024;
    try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
      OutputStream out = socket.getOutputStream();
      out.write(
          ("PUT /api/v1/files HTTP/1.1\r\nHost: localhost\r\nContent-Type: image/jpeg\r\n"
                  + "Content-Length: "
                  + length
                  + "\r\nConnection: close\r\n\r\n")
              .getBytes(StandardCharsets.US_ASCII));
      out.write(new byte[length / 2]);
      out.flush();

      // The service has part of the file while the rest is not sent yet.
      await().atMost(Duration.ofSeconds(5)).until(() -> APP.bytes.get() > 1024 * 1024);

      out.write(new byte[length / 2]);
      out.flush();
      var reader =
          new BufferedReader(
              new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
      assertThat(reader.readLine()).startsWith("HTTP/1.1 200");
    }
  }
}
