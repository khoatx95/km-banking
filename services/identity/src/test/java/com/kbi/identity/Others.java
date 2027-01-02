package com.kbi.identity;

import com.kbi.standin.IntegrationRecord;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * The token endpoint, the application service and the integration service, as their contracts
 * answer. Tests make them slow or make them fail.
 */
final class Others {
  /** A request that arrived. */
  record Request(String method, String path, Map<String, String> headers, String body) {}

  final List<Request> requests = new CopyOnWriteArrayList<>();

  /** Path fragments that are answered with a status instead. */
  final Map<String, Integer> failing = new ConcurrentHashMap<>();

  private final IntegrationRecord record = new IntegrationRecord();

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

  /** What the telecom operator says next. */
  volatile String owner = "MATCH";

  /** An answer of the application service, in the shape of its contract. */
  static final String APPLICANT =
      """
      {"version": 1, "source": "CUSTOMER", "recordedAt": "2026-12-01T00:00:00Z",
       "values": {"identityNumber": {"value": "001099000001", "source": "CUSTOMER"},
                  "fullName": {"value": "NGUYEN VAN A", "source": "CUSTOMER"}}}
      """;

  /** What the application service knows about an applicant. */
  volatile String data = APPLICANT;

  private final HttpServer server;

  Others() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
    server.createContext("/", this::handle);
    server.setExecutor(Executors.newCachedThreadPool());
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  List<Request> received(String fragment) {
    return requests.stream().filter(request -> request.path().contains(fragment)).toList();
  }

  /** The text messages sent to the number, oldest first. */
  List<String> messagesTo(String phoneNumber) {
    return received("/v1/telco/sms").stream()
        .map(Request::body)
        .filter(body -> body.contains(phoneNumber))
        .toList();
  }

  void reset() {
    failing.clear();
    delayed.clear();
    owner = "MATCH";
    data = APPLICANT;
  }

  private void handle(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    Map<String, String> headers = new ConcurrentHashMap<>();
    exchange
        .getRequestHeaders()
        .forEach((name, values) -> headers.put(name.toLowerCase(Locale.ROOT), values.get(0)));
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    requests.add(new Request(exchange.getRequestMethod(), path, headers, body));
    wait(path);
    int status =
        failing.entrySet().stream()
            .filter(entry -> path.contains(entry.getKey()))
            .map(Map.Entry::getValue)
            .findFirst()
            .orElse(200);
    var stored = record.earlier(path, body);
    record.record(path, body, status);
    if (stored.isPresent()) {
      answer(exchange, stored.get().status(), stored.get().body());
      return;
    }
    if (status != 200) {
      answer(exchange, status, "");
      return;
    }
    answer(exchange, 200, route(path));
  }

  private String route(String path) {
    if (path.equals("/token")) {
      return "{\"access_token\":\"service-token\",\"expires_in\":300}";
    }
    if (path.endsWith("/data")) {
      return data;
    }
    if (path.endsWith("/recovery-consents")) {
      return "{\"consentId\":\"" + UUID.randomUUID() + "\"}";
    }
    String result = path.endsWith("sim-owner-checks") ? ",\"result\":\"" + owner + "\"" : "";
    return "{\"operationId\":\""
        + UUID.randomUUID()
        + "\",\"outcome\":\"SUCCEEDED\""
        + result
        + "}";
  }

  private void wait(String path) {
    delayed.forEach((fragment, millis) -> {
      if (path.contains(fragment)) {
        try {
          Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
        }
      }
    });
  }

  private static void answer(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
    if (bytes.length > 0) {
      exchange.getResponseBody().write(bytes);
    }
    exchange.close();
  }
}
