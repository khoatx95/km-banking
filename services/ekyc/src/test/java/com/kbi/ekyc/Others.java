package com.kbi.ekyc;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * The token endpoint and the application, document and integration services, as their contracts
 * answer. Tests change what the providers find, and make calls slow or fail.
 */
final class Others {
  /** A request that arrived. */
  record Request(String method, String path, Map<String, String> headers, String body) {}

  /** What an applicant captured, and whether the national identity system may be asked. */
  record Capture(String chip, boolean nationalIdConsent, List<String> kinds) {}

  static final List<String> ALL_KINDS =
      List.of("ID_FRONT", "ID_BACK", "SELFIE", "PORTRAIT", "CHIP");

  final List<Request> requests = new CopyOnWriteArrayList<>();

  /** Path fragments that are answered with a status instead. */
  final Map<String, Integer> failing = new ConcurrentHashMap<>();

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

  /** What each application captured, by application ID. */
  final Map<String, Capture> captures = new ConcurrentHashMap<>();

  /** Which application each grant reads for, by grant. */
  private final Map<String, String> grants = new ConcurrentHashMap<>();

  volatile boolean authentic;
  volatile String registeredName = "";
  volatile String printedName = "";
  volatile double confidence;
  volatile double likeness;
  volatile double attack;

  /** The operation of integration that the provider declines, as a path fragment. */
  volatile String declined = "";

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
    reset();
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
    authentic = true;
    registeredName = "NGUYEN VAN TEST";
    printedName = "NGUYEN VAN TEST";
    confidence = 0.98;
    likeness = 0.97;
    attack = 0.02;
    declined = "";
  }

  /** The chip of the test citizen, as the app reads it (DEC-030). */
  static String chip(String dateOfBirth, String nationality, String dateOfExpiry) {
    return String.format(
        """
        {"documentNumber": "001090000001", "identityNumber": "001090000001",
        "fullName": "NGUYEN VAN TEST", "dateOfBirth": "%s", "sex": "M", "nationality": "%s",
        "permanentAddress": "1 Test Street, Ha Noi", "dateOfExpiry": "%s",
        "securityObject": "c2VjdXJpdHktb2JqZWN0"}
        """,
        dateOfBirth, nationality, dateOfExpiry);
  }

  static String chip() {
    return chip("1990-01-01", "VNM", "2040-01-01");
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
    String found = route(path, body);
    int status = path.equals("/v1/read-grants") || path.endsWith("/data-versions") ? 201 : 200;
    answer(exchange, found.isEmpty() ? 404 : status, found);
  }

  private String route(String path, String body) {
    if (path.equals("/token")) {
      return "{\"access_token\":\"service-token\",\"expires_in\":300}";
    }
    if (path.equals("/v1/read-grants")) {
      // As document makes them: 43 characters.
      String grant = (UUID.randomUUID() + "-" + UUID.randomUUID()).substring(0, 43);
      grants.put(grant, Events.JSON.readTree(body).get("applicationId").asString());
      return "{\"grant\":\"" + grant + "\",\"expiresAt\":\"2030-01-01T00:00:00Z\"}";
    }
    if (path.startsWith("/v1/read-grants/")) {
      String grant = segment(path, 3);
      Capture capture = captures.get(grants.getOrDefault(grant, ""));
      return capture == null ? "" : capture.chip();
    }
    if (path.startsWith("/v1/applications/")) {
      return application(segment(path, 3), path);
    }
    return provider(path);
  }

  private static String segment(String path, int index) {
    return Path.of(path).getName(index - 1).toString();
  }

  private String application(String applicationId, String path) {
    Capture capture = captures.get(applicationId);
    if (capture == null) {
      return path.endsWith("/files") ? "{\"items\":[],\"nextCursor\":null}" : "";
    }
    if (path.endsWith("/files")) {
      List<String> items = new ArrayList<>();
      for (String kind : capture.kinds()) {
        items.add(
            "{\"fileId\":\""
                + UUID.nameUUIDFromBytes((applicationId + kind).getBytes(StandardCharsets.UTF_8))
                + "\",\"kind\":\""
                + kind
                + "\",\"contentType\":\"image/jpeg\",\"sha256\":\""
                + "0".repeat(64)
                + "\",\"size\":100,\"uploadedAt\":\"2026-12-01T00:00:00Z\"}");
      }
      return "{\"items\":[" + String.join(",", items) + "],\"nextCursor\":null}";
    }
    if (path.endsWith("/consents")) {
      return "{\"items\":["
          + (capture.nationalIdConsent()
              ? "{\"consentId\":\"6f2b9f4e-1111-4222-8333-944455556666\","
                  + "\"purpose\":\"NATIONAL_ID_DATA\",\"textVersion\":\"1\","
                  + "\"recordedAt\":\"2026-12-01T00:00:00Z\"}"
              : "")
          + "]}";
    }
    return "{\"version\":1,\"source\":\"CHIP\",\"recordedAt\":\"2026-12-01T00:00:00Z\","
        + "\"values\":{}}";
  }

  private String provider(String path) {
    if (!declined.isEmpty() && path.contains(declined)) {
      return operation("DECLINED", "");
    }
    if (path.endsWith("chip-verifications")) {
      return succeeded("{\"authentic\":" + authentic + "}");
    }
    if (path.endsWith("identity-data")) {
      return succeeded(
          "{\"fullName\":\""
              + registeredName
              + "\",\"dateOfBirth\":\"1990-01-01\",\"nationality\":\"VN\"}");
    }
    if (path.endsWith("text-extractions")) {
      return succeeded(
          "{\"fields\":{\"fullName\":\""
              + printedName
              + "\",\"identityNumber\":\"001090000001\"},\"confidence\":"
              + confidence
              + ",\"modelVersion\":\"ocr-1\"}");
    }
    if (path.endsWith("face-matches")) {
      return succeeded("{\"score\":" + likeness + ",\"modelVersion\":\"face-1\"}");
    }
    if (path.endsWith("attack-detections")) {
      return succeeded("{\"score\":" + attack + ",\"modelVersion\":\"pad-1\"}");
    }
    return "";
  }

  private static String succeeded(String result) {
    return operation("SUCCEEDED", ",\"result\":" + result);
  }

  private static String operation(String outcome, String result) {
    return "{\"operationId\":\""
        + UUID.randomUUID()
        + "\",\"outcome\":\""
        + outcome
        + "\",\"at\":\"2026-12-01T00:00:00Z\",\"reasonCodes\":[]"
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
