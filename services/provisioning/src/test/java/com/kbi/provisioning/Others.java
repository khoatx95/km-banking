package com.kbi.provisioning;

import com.kbi.standin.IntegrationRecord;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The token endpoint, the application service and the core banking operations of integration, as
 * their contracts answer. The core banking here keeps what it creates, so that a test can see how
 * many records exist. Tests make calls slow, fail or lose their answer.
 */
final class Others {
  /** A request that arrived. */
  record Request(
      String method, String path, Map<String, String> headers, String body, int connection) {}

  /** The records of one application in the core banking system. */
  record Records(@Nullable String customer, @Nullable String account, boolean closed) {}

  private record Reply(int status, String body) {}

  final List<Request> requests = new CopyOnWriteArrayList<>();

  /** Path fragments that are answered with a status instead. */
  final Map<String, Integer> failing = new ConcurrentHashMap<>();

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

  /** Path fragments that are carried out, and whose answer is then lost. */
  final Set<String> lost = ConcurrentHashMap.newKeySet();

  /** Path fragments that the provider declines. */
  final Set<String> declined = ConcurrentHashMap.newKeySet();

  /** The customer data of application, by application ID. */
  final Map<String, String> data = new ConcurrentHashMap<>();

  /** The customer records, by identity number. */
  final Map<String, String> customers = new ConcurrentHashMap<>();

  /** The records of each application, by application ID. */
  final Map<String, Records> records = new ConcurrentHashMap<>();

  private final IntegrationRecord record = new IntegrationRecord();

  private final Set<String> references = ConcurrentHashMap.newKeySet();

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

  /** The requests of one core banking operation for one application. */
  List<Request> bank(String operation, UUID application) {
    return received("/v1/core-banking/" + operation).stream()
        .filter(request -> request.body().contains(application.toString()))
        .toList();
  }

  void reset() {
    failing.clear();
    delayed.clear();
    lost.clear();
    declined.clear();
  }

  /** Puts the customer data of the application. */
  void customer(UUID application, String identityNumber) {
    var values = new LinkedHashMap<String, Object>();
    Map.of(
            "fullName", "NGUYEN VAN TEST",
            "dateOfBirth", "1990-01-01",
            "identityNumber", identityNumber,
            "permanentAddress", "1 Test Street, Ha Noi")
        .forEach((field, value) -> values.put(field, Map.of("value", value, "source", "CHIP")));
    data.put(
        application.toString(),
        Events.JSON.writeValueAsString(
            Map.of(
                "version",
                1,
                "source",
                "CHIP",
                "recordedAt",
                "2026-12-01T00:00:00Z",
                "values",
                values)));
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
    var stored = record.earlier(path, body);
    if (stored.isPresent()) {
      answer(exchange, new Reply(stored.get().status(), stored.get().body()));
      return;
    }
    Reply reply =
        failing.entrySet().stream()
            .filter(entry -> path.contains(entry.getKey()))
            .map(entry -> new Reply(entry.getValue(), ""))
            .findFirst()
            .orElseGet(() -> route(path, body));
    if (lost.stream().anyMatch(path::contains)) {
      reply = new Reply(504, "{\"outcome\":\"OUTCOME_UNKNOWN\"}");
    }
    record.record(path, body, reply.status());
    answer(exchange, reply);
  }

  private Reply route(String path, String body) {
    if (path.equals("/token")) {
      return new Reply(200, "{\"access_token\":\"service-token\",\"expires_in\":300}");
    }
    if (path.startsWith("/v1/applications/")) {
      String found = data.get(Path.of(path).getName(2).toString());
      return found == null ? new Reply(404, "") : new Reply(200, found);
    }
    if (path.startsWith("/v1/core-banking/")) {
      return coreBank(Path.of(path).getName(2).toString(), Events.JSON.readTree(body), path);
    }
    return new Reply(404, "");
  }

  private synchronized Reply coreBank(String operation, JsonNode request, String path) {
    String application = request.get("applicationId").asString();
    String reference = operation + " " + request.get("reference").asString();
    boolean repeated = !references.add(reference);
    if (declined.stream().anyMatch(path::contains)) {
      return result("DECLINED", new Records(null, null, false));
    }
    Records known = records.getOrDefault(application, new Records(null, null, false));
    JsonNode wanted = request.path("data");
    Records next = repeated ? known : after(operation, known, wanted);
    if (operation.equals("customer-searches")) {
      return result(
          "SUCCEEDED",
          new Records(customers.get(wanted.get("identityNumber").asString()), null, false));
    }
    if (!operation.equals("reference-searches")) {
      records.put(application, next);
    }
    return result("SUCCEEDED", next);
  }

  /** What the system holds after the operation. */
  private Records after(String operation, Records known, JsonNode wanted) {
    return switch (operation) {
      case "customers" ->
          new Records(
              customers.computeIfAbsent(
                  wanted.get("identityNumber").asString(), number -> "CUST-" + UUID.randomUUID()),
              known.account(),
              false);
      case "accounts" ->
          new Records(
              wanted.get("customerReference").asString(),
              known.account() != null ? known.account() : "ACC-" + UUID.randomUUID(),
              false);
      case "closures" -> new Records(known.customer(), known.account(), true);
      default -> known;
    };
  }

  private static Reply result(String outcome, Records found) {
    var values = new LinkedHashMap<String, Object>();
    if (found.customer() != null) {
      values.put("customerReference", found.customer());
    }
    if (found.account() != null) {
      values.put("accountReference", found.account());
    }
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
                List.of(),
                "result",
                values)));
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
