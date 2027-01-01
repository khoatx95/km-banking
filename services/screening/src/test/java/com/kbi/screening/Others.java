package com.kbi.screening;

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

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

  /** The list entries that the watchlist provider finds next, as JSON. */
  volatile String watchlist = "[]";

  /** The result of the customer search of the core bank. */
  volatile String records = "{}";

  /** What integration says about each search. */
  volatile String outcome = "SUCCEEDED";

  /** What the application service knows about each applicant, by application ID. */
  final Map<String, String> data = new ConcurrentHashMap<>();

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

  void reset() {
    failing.clear();
    delayed.clear();
    watchlist = "[]";
    records = "{}";
    outcome = "SUCCEEDED";
  }

  /** An answer of the application service, in the shape of its contract. */
  static String applicant(String fullName, String identityNumber) {
    return String.format(
        """
        {"version": 1, "source": "CUSTOMER", "recordedAt": "2026-12-01T00:00:00Z",
        "values": {"fullName": {"value": "%s", "source": "CUSTOMER"},
        "identityNumber": {"value": "%s", "source": "CUSTOMER"},
        "dateOfBirth": {"value": "1990-02-03", "source": "CUSTOMER"},
        "nationality": {"value": "VNM", "source": "CUSTOMER"}}}
        """,
        fullName, identityNumber);
  }

  /** An answer of a search of the integration service, in the shape of its contract. */
  String search(String result) {
    return String.format(
        """
        {"operationId": "%s", "outcome": "%s", "at": "2026-12-01T00:00:00Z", "reasonCodes": [],
        "result": %s}
        """,
        UUID.randomUUID(), outcome, result);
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
    Integer refused =
        failing.entrySet().stream()
            .filter(entry -> path.contains(entry.getKey()))
            .map(Map.Entry::getValue)
            .findFirst()
            .orElse(null);
    if (refused != null) {
      answer(exchange, refused, "");
      return;
    }
    String found = route(path);
    answer(exchange, found.isEmpty() ? 404 : 200, found);
  }

  private String route(String path) {
    if (path.equals("/token")) {
      return "{\"access_token\":\"service-token\",\"expires_in\":300}";
    }
    if (path.endsWith("/data")) {
      return data.getOrDefault(
          path.substring("/v1/applications/".length(), path.length() - "/data".length()), "");
    }
    if (path.endsWith("watchlist/searches")) {
      return search("{\"dataAsOf\": \"2026-12-20T00:00:00Z\", \"matches\": " + watchlist + "}");
    }
    return search(records);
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
