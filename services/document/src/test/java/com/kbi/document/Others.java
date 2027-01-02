package com.kbi.document;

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
import java.util.stream.Collectors;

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

  /** The consents of each application, by application ID. */
  final Map<String, List<String>> consents = new ConcurrentHashMap<>();

  /** What identity says of each recovery, by recovery ID. */
  final Map<String, String> recoveries = new ConcurrentHashMap<>();

  /** The data of each applicant, by application ID. */
  final Map<String, String> data = new ConcurrentHashMap<>();

  /** What integration says about each operation. */
  volatile String outcome = "SUCCEEDED";

  /** The operation ID of each signing, by the reference of the request. */
  final Map<String, UUID> signings = new ConcurrentHashMap<>();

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
    outcome = "SUCCEEDED";
  }

  /** An answer of identity about a recovery. */
  static String recovery(UUID application, String status, boolean consented) {
    return String.format(
        """
        {"applicationId": "%s", "status": "%s", "consentRecorded": %s}
        """,
        application, status, consented);
  }

  /** An answer of the application service, in the shape of its contract. */
  static String applicant(String fullName) {
    return String.format(
        """
        {"version": 1, "source": "CUSTOMER", "recordedAt": "2026-12-01T00:00:00Z",
        "values": {"fullName": {"value": "%s", "source": "CUSTOMER"}}}
        """,
        fullName);
  }

  /** The page of consents, in the shape of the contract of application. */
  static String consentPage(List<String> purposes) {
    String items =
        purposes.stream()
            .map(purpose ->
                String.format(
                    """
                    {"consentId": "%s", "purpose": "%s", "textVersion": "1",
                    "recordedAt": "2026-12-01T00:00:00Z"}\
                    """,
                    UUID.randomUUID(), purpose))
            .collect(Collectors.joining(","));
    return "{\"items\": [" + items + "]}";
  }

  /** An answer of integration to a signing or to its evidence, in the shape of its contract. */
  String operation(UUID id, String rest) {
    return String.format(
        """
        {"operationId": "%s", "outcome": "%s", "at": "2026-12-01T00:00:00Z", "reasonCodes": []%s}
        """,
        id, outcome, rest);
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
    var stored = record.earlier(path, body);
    record.record(path, body, refused == null ? 200 : refused);
    if (stored.isPresent()) {
      answer(exchange, stored.get().status(), stored.get().body());
      return;
    }
    if (refused != null) {
      answer(exchange, refused, "");
      return;
    }
    String found = route(path, body);
    answer(exchange, found.isEmpty() ? 404 : 200, found);
  }

  private String route(String path, String body) {
    if (path.equals("/token")) {
      return "{\"access_token\":\"service-token\",\"expires_in\":300}";
    }
    if (path.startsWith("/v1/recoveries/")) {
      return recoveries.getOrDefault(path.substring("/v1/recoveries/".length()), "");
    }
    if (path.endsWith("/consents")) {
      var purposes = consents.get(application(path, "/consents"));
      return purposes == null ? "" : consentPage(purposes);
    }
    if (path.endsWith("/data")) {
      return data.getOrDefault(application(path, "/data"), "");
    }
    String reference = Events.JSON.readTree(body).path("reference").asString("");
    if (path.endsWith("e-signature/signings")) {
      UUID id = signings.computeIfAbsent(reference, key -> UUID.randomUUID());
      return operation(id, ", \"providerReference\": \"sig-" + id + "\"");
    }
    if (path.endsWith("evidence-requests")) {
      return operation(
          UUID.randomUUID(),
          ", \"result\": {\"signature\": \"c2lnbmVk\", \"certificateChain\": [],"
              + " \"signedAt\": \"2026-12-01T00:00:00Z\"}");
    }
    return "";
  }

  private static String application(String path, String suffix) {
    return path.substring("/v1/applications/".length(), path.length() - suffix.length());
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
