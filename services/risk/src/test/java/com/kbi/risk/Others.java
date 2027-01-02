package com.kbi.risk;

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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;

/**
 * The token endpoint and the ekyc, screening and identity services, as their contracts answer.
 * Tests put results there, and make calls slow or fail.
 */
final class Others {
  /** A request that arrived. */
  record Request(String method, String path, Map<String, String> headers, String body) {}

  /** What an eKYC check found; without evidence there was nothing to check. */
  record Ekyc(
      String outcome,
      boolean evidence,
      boolean adult,
      boolean citizen,
      @Nullable Double faceScore,
      @Nullable Double attackScore,
      @Nullable Double textConfidence) {
    static Ekyc passed() {
      return scores(0.97, 0.02, 0.98);
    }

    static Ekyc scores(
        @Nullable Double face, @Nullable Double attack, @Nullable Double textConfidence) {
      return new Ekyc("PASSED", true, true, true, face, attack, textConfidence);
    }
  }

  final List<Request> requests = new CopyOnWriteArrayList<>();

  /** Path fragments that are answered with a status instead. */
  final Map<String, Integer> failing = new ConcurrentHashMap<>();

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

  /** The checks of ekyc and screening, by check ID. */
  final Map<String, String> checks = new ConcurrentHashMap<>();

  /** The number owner check of identity, by application ID. */
  final Map<String, String> owners = new ConcurrentHashMap<>();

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
  }

  /** Puts an eKYC check of the application and returns its ID. */
  UUID ekyc(UUID application, Ekyc found) {
    UUID check = UUID.randomUUID();
    String evidence =
        found.evidence()
            ? "{\"chipAuthentic\":true,\"adult\":"
                + found.adult()
                + ",\"citizen\":"
                + found.citizen()
                + ",\"faceMatchScore\":"
                + found.faceScore()
                + ",\"onboardingFaceMatchScore\":null,\"attackScore\":"
                + found.attackScore()
                + ",\"textConfidence\":"
                + found.textConfidence()
                + ",\"modelVersions\":[\"face-1\"],\"thresholds\":{\"facePass\":0.8,"
                + "\"faceReview\":0.65,\"attackReview\":0.3,\"attackReject\":0.7,"
                + "\"textConfidence\":0.8}}"
            : "null";
    checks.put(
        check.toString(),
        common(check, application, found.outcome())
            + ",\"type\":\"ONBOARDING\",\"evidence\":"
            + evidence
            + "}");
    return check;
  }

  /** Puts a screening of the application and returns its ID; reason codes make it a hit. */
  UUID screening(UUID application, String... codes) {
    UUID check = UUID.randomUUID();
    String reasons = Events.JSON.writeValueAsString(List.of(codes));
    checks.put(
        check.toString(),
        common(check, application, codes.length == 0 ? "CLEAR" : "HIT", reasons)
            + ",\"lists\":[],\"matches\":[]}");
    return check;
  }

  private static String common(UUID check, UUID application, String outcome) {
    return common(check, application, outcome, "[]");
  }

  private static String common(UUID check, UUID application, String outcome, String reasons) {
    return "{\"checkId\":\""
        + check
        + "\",\"applicationId\":\""
        + application
        + "\",\"outcome\":\""
        + outcome
        + "\",\"checkedAt\":\"2026-12-01T00:00:00Z\",\"policyVersion\":\"1\",\"reasonCodes\":"
        + reasons;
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
    if (path.startsWith("/v1/checks/")) {
      return checks.getOrDefault(segment(path, 3), "");
    }
    String owner = owners.get(segment(path, 3));
    return owner == null ? "" : "{\"outcome\":\"" + owner + "\"}";
  }

  private static String segment(String path, int index) {
    return Path.of(path).getName(index - 1).toString();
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
