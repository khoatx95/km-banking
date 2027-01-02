package com.kbi.review;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The token endpoint and the risk, ekyc, screening and document services, as their contracts
 * answer. Tests put results there, and make calls slow or fail.
 */
final class Others {
  /** A request that arrived. */
  record Request(
      String method, String path, Map<String, String> headers, String body, int connection) {}

  /** The text and the type of one file; the bytes are the text in Latin-1. */
  record File(UUID fileId, String kind, String contentType, String content) {}

  private record Reply(int status, String contentType, String body) {
    static Reply json(int status, String body) {
      return new Reply(status, "application/json", body);
    }

    static Reply missing() {
      return json(404, "");
    }
  }

  final List<Request> requests = new CopyOnWriteArrayList<>();

  /** Path fragments that are answered with a status instead. */
  final Map<String, Integer> failing = new ConcurrentHashMap<>();

  /** Path fragments whose answer is late by so many milliseconds. */
  final Map<String, Long> delayed = new ConcurrentHashMap<>();

  /** The decisions of risk and the checks of ekyc and screening, by ID. */
  final Map<String, String> findings = new ConcurrentHashMap<>();

  /** The files of document, by application ID. */
  final Map<String, List<File>> files = new ConcurrentHashMap<>();

  /** The captures of each recovery in document, by recovery ID. */
  final Map<String, List<File>> captures = new ConcurrentHashMap<>();

  private final Map<String, File> grants = new ConcurrentHashMap<>();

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

  /** Puts a passed eKYC check of the application and returns its ID. */
  UUID ekyc(UUID application) {
    UUID check = UUID.randomUUID();
    findings.put(
        check.toString(),
        common(check, application, "PASSED", List.of())
            + ",\"type\":\"ONBOARDING\",\"evidence\":{\"chipAuthentic\":true,\"adult\":true,"
            + "\"citizen\":true,"
            + "\"faceMatchScore\":0.97,\"onboardingFaceMatchScore\":null,"
            + "\"attackScore\":0.02,\"textConfidence\":null,"
            + "\"modelVersions\":[\"face-1\"],\"thresholds\":{\"facePass\":0.8,"
            + "\"faceReview\":0.65,\"attackReview\":0.3,\"attackReject\":0.7,"
            + "\"textConfidence\":0.8}}}");
    return check;
  }

  /** Puts a screening of the application and returns its ID; reason codes make it a hit. */
  UUID screening(UUID application, List<String> codes) {
    UUID check = UUID.randomUUID();
    String matches =
        codes.isEmpty()
            ? "[]"
            : "[{\"source\":\"WATCHLIST\",\"list\":\"UN consolidated\","
                + "\"listVersion\":\"2026-12\",\"score\":0.93,\"topic\":\"sanction\"}]";
    findings.put(
        check.toString(),
        common(check, application, codes.isEmpty() ? "CLEAR" : "HIT", codes)
            + ",\"lists\":[],\"matches\":"
            + matches
            + "}");
    return check;
  }

  /** Puts a risk decision for review over the two checks and returns its ID. */
  UUID decision(
      UUID application, List<String> codes, @Nullable UUID ekyc, @Nullable UUID screening) {
    UUID decision = UUID.randomUUID();
    findings.put(
        decision.toString(),
        "{\"decisionId\":\""
            + decision
            + "\",\"applicationId\":\""
            + application
            + "\",\"outcome\":\"REVIEW\",\"score\":40,\"reasonCodes\":"
            + Events.JSON.writeValueAsString(codes)
            + ",\"decidedAt\":\"2026-12-01T00:00:00Z\",\"policyVersion\":\"2026-12-1\","
            + "\"inputs\":{\"ekyc\":"
            + input(ekyc, "\"passed\":true,\"scores\":null")
            + ",\"screening\":"
            + input(screening, "\"hit\":false,\"reasonCodes\":[]")
            + ",\"simOwner\":\"MATCH\"}}");
    return decision;
  }

  /** Puts the files of the application: the chip data and a selfie. */
  List<File> applicantFiles(UUID application, String chip) {
    var stored =
        new ArrayList<>(
            List.of(
                new File(UUID.randomUUID(), "CHIP", "application/json", chip),
                new File(UUID.randomUUID(), "SELFIE", "image/jpeg", "not-really-an-image")));
    files.put(application.toString(), stored);
    return stored;
  }

  private static String input(@Nullable UUID check, String rest) {
    return check == null ? "null" : "{\"checkId\":\"" + check + "\"," + rest + "}";
  }

  private static String common(UUID check, UUID application, String outcome, List<String> codes) {
    return "{\"checkId\":\""
        + check
        + "\",\"applicationId\":\""
        + application
        + "\",\"outcome\":\""
        + outcome
        + "\",\"checkedAt\":\"2026-12-01T00:00:00Z\",\"policyVersion\":\"1\",\"reasonCodes\":"
        + Events.JSON.writeValueAsString(codes);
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
            .map(entry -> Reply.json(entry.getValue(), ""))
            .findFirst()
            .orElseGet(() -> route(path, body));
    answer(exchange, reply);
  }

  private Reply route(String path, String body) {
    if (path.equals("/token")) {
      return Reply.json(200, "{\"access_token\":\"service-token\",\"expires_in\":300}");
    }
    if (path.startsWith("/v1/decisions/") || path.startsWith("/v1/checks/")) {
      String found = findings.get(segment(path, 3));
      return found == null ? Reply.missing() : Reply.json(200, found);
    }
    if (path.startsWith("/v1/applications/")) {
      return list(files.getOrDefault(segment(path, 3), List.of()));
    }
    if (path.startsWith("/v1/recoveries/")) {
      return list(captures.getOrDefault(segment(path, 3), List.of()));
    }
    if (path.equals("/v1/read-grants")) {
      return grant(body);
    }
    File granted = path.startsWith("/v1/read-grants/") ? grants.remove(segment(path, 3)) : null;
    return granted == null
        ? Reply.missing()
        : new Reply(200, granted.contentType(), granted.content());
  }

  private Reply list(List<File> stored) {
    var items = new ArrayList<Map<String, Object>>();
    for (File file : stored) {
      var item = new LinkedHashMap<String, Object>();
      item.put("fileId", file.fileId().toString());
      item.put("kind", file.kind());
      item.put("contentType", file.contentType());
      item.put("sha256", "0".repeat(64));
      item.put("size", file.content().length());
      item.put("uploadedAt", "2026-12-01T00:00:00Z");
      items.add(item);
    }
    return Reply.json(200, Events.JSON.writeValueAsString(Map.of("items", items)));
  }

  private Reply grant(String body) {
    var wanted = Events.JSON.readTree(body);
    String application = wanted.get("applicationId").asString();
    String fileId = wanted.get("fileId").asString();
    // A grant is for a file of the application, a capture of its recovery included.
    return Stream.concat(
            files.getOrDefault(application, List.of()).stream(),
            captures.values().stream().flatMap(List::stream))
        .filter(file -> file.fileId().toString().equals(fileId))
        .findFirst()
        .map(file -> {
          String grant = (UUID.randomUUID().toString() + UUID.randomUUID()).substring(0, 43);
          grants.put(grant, file);
          return Reply.json(
              201, "{\"grant\":\"" + grant + "\",\"expiresAt\":\"2026-12-01T00:01:00Z\"}");
        })
        .orElseGet(Reply::missing);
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

  private static void answer(HttpExchange exchange, Reply reply) throws IOException {
    byte[] bytes = reply.body().getBytes(StandardCharsets.ISO_8859_1);
    exchange.getResponseHeaders().add("Content-Type", reply.contentType());
    exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
    if (bytes.length > 0) {
      exchange.getResponseBody().write(bytes);
    }
    exchange.close();
  }
}
