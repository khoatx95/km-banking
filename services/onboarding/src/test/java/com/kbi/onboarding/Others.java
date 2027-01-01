package com.kbi.onboarding;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;

/**
 * The identity and application services and the token endpoint, as DEC-025 describes their answers.
 * Tests make them slow or make them fail.
 */
final class Others {
  /** A request that arrived. */
  record Request(String method, String path, Map<String, String> headers, String body) {}

  final List<Request> requests = new CopyOnWriteArrayList<>();
  final Map<String, UUID> subjects = new ConcurrentHashMap<>();

  /** Path fragments that are answered with a status instead. */
  final Map<String, Integer> failing = new ConcurrentHashMap<>();

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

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

  /** A confirmed phone verification of the subject. */
  UUID verification(UUID subject) {
    UUID verification = UUID.randomUUID();
    subjects.put(verification.toString(), subject);
    return verification;
  }

  List<Request> received(String fragment) {
    return requests.stream().filter(request -> request.path().contains(fragment)).toList();
  }

  void reset() {
    failing.clear();
    delayed.clear();
  }

  private void handle(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    Map<String, String> headers = new ConcurrentHashMap<>();
    exchange
        .getRequestHeaders()
        .forEach(
            (name, values) -> headers.put(name.toLowerCase(java.util.Locale.ROOT), values.get(0)));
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
      answer(exchange, refused, null);
      return;
    }
    route(exchange, path, body);
  }

  private void route(HttpExchange exchange, String path, String body) throws IOException {
    if (path.equals("/token")) {
      answer(exchange, 200, "{\"access_token\":\"service-token\",\"expires_in\":300}");
    } else if (path.equals("/v1/phone-verifications")) {
      answer(
          exchange,
          201,
          "{\"verificationId\":\""
              + UUID.randomUUID()
              + "\",\"expiresAt\":\""
              + Instant.now().plusSeconds(180)
              + "\"}");
    } else if (path.endsWith("/attempts")) {
      int status = body.contains("000000") ? 422 : body.contains("111111") ? 410 : 204;
      answer(exchange, status, null);
    } else if (path.startsWith("/v1/phone-verifications/")) {
      UUID subject = subjects.get(path.substring(path.lastIndexOf('/') + 1));
      answer(
          exchange,
          subject == null ? 404 : 200,
          subject == null ? null : "{\"subjectId\":\"" + subject + "\"}");
    } else if (path.endsWith("/passkey-options")) {
      answer(exchange, 200, "{\"challenge\":\"Y2hhbGxlbmdl\"}");
    } else if (path.endsWith("/consents") || path.endsWith("/data-versions")) {
      answer(exchange, 201, "{}");
    } else {
      answer(exchange, 204, null);
    }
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

  private static void answer(HttpExchange exchange, int status, @Nullable String body)
      throws IOException {
    byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
    if (bytes.length > 0) {
      exchange.getResponseBody().write(bytes);
    }
    exchange.close();
  }
}
