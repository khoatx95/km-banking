package com.kbi.notification;

import com.kbi.standin.IntegrationRecord;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * The services that notification calls: identity, application, integration and the token endpoint.
 */
final class Others {
  /** A request that arrived. */
  record Request(
      String method, String path, Map<String, String> headers, String body, int connection) {}

  private record Reply(int status, String body) {}

  final List<Request> requests = new CopyOnWriteArrayList<>();

  /** Path fragments that are answered with a status instead. */
  final Map<String, Integer> failing = new ConcurrentHashMap<>();

  private final IntegrationRecord record = new IntegrationRecord();

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

  /** Path fragments that the provider declines. */
  final Set<String> declined = ConcurrentHashMap.newKeySet();

  /** The verified number of each application, by application ID. */
  final Map<String, String> phones = new ConcurrentHashMap<>();

  /** The email address of each application that gave one, by application ID. */
  final Map<String, String> emails = new ConcurrentHashMap<>();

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

  /** The requests to one messaging operation for one application. */
  List<Request> sent(String operation, UUID application) {
    return received(operation).stream()
        .filter(request -> request.body().contains(application.toString()))
        .toList();
  }

  void reset() {
    failing.clear();
    delayed.clear();
    declined.clear();
  }

  private void handle(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    Map<String, String> headers = new ConcurrentHashMap<>();
    exchange
        .getRequestHeaders()
        .forEach((name, values) -> headers.put(name.toLowerCase(Locale.ROOT), values.get(0)));
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    int connection = exchange.getRemoteAddress().getPort();
    requests.add(new Request(exchange.getRequestMethod(), path, headers, body, connection));
    wait(path);
    Reply reply =
        failing.entrySet().stream()
            .filter(entry -> path.contains(entry.getKey()))
            .map(entry -> new Reply(entry.getValue(), ""))
            .findFirst()
            .orElseGet(() -> route(path));
    var stored = record.earlier(path, body);
    record.record(path, body, reply.status());
    answer(
        exchange, stored.map(earlier -> new Reply(earlier.status(), earlier.body())).orElse(reply));
  }

  private Reply route(String path) {
    if (path.equals("/token")) {
      return new Reply(200, "{\"access_token\":\"service-token\",\"expires_in\":300}");
    }
    if (path.startsWith("/v1/applications/")) {
      String application = Path.of(path).getName(2).toString();
      return path.endsWith("/contact") ? contact(application) : data(application);
    }
    String outcome = declined.stream().anyMatch(path::contains) ? "DECLINED" : "SUCCEEDED";
    return new Reply(
        200,
        Events.JSON.writeValueAsString(
            Map.of(
                "operationId",
                UUID.randomUUID().toString(),
                "outcome",
                outcome,
                "at",
                "2026-12-01T00:00:00Z",
                "reasonCodes",
                List.of())));
  }

  private Reply contact(String application) {
    String number = phones.get(application);
    return number == null
        ? new Reply(404, "")
        : new Reply(200, Events.JSON.writeValueAsString(Map.of("phoneNumber", number)));
  }

  private Reply data(String application) {
    String address = emails.get(application);
    Map<String, Object> values =
        address == null
            ? Map.of()
            : Map.of("email", Map.of("value", address, "source", "CUSTOMER"));
    return new Reply(200, Events.JSON.writeValueAsString(Map.of("version", 1, "values", values)));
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

  private static void answer(HttpExchange exchange, Reply reply) throws IOException {
    byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
    if (bytes.length > 0) {
      exchange.getResponseBody().write(bytes);
    }
    exchange.close();
  }
}
