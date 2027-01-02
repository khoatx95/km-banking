package com.kbi.ekyc;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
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

  /** How alike the selfie of a recovery and that of the onboarding are. */
  volatile double earlierLikeness;

  /** The identity number that the account was opened with. */
  volatile String accountNumber = "";

  /** The kinds of file of each recovery, by recovery ID. */
  final Map<String, List<String>> recoveries = new ConcurrentHashMap<>();

  /** The content of the uploaded portrait file, as document recorded its digest. */
  volatile byte[] portraitFile = PORTRAIT;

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
    earlierLikeness = 0.93;
    accountNumber = "001090000001";
    declined = "";
    portraitFile = PORTRAIT;
  }

  /** The portrait file of the test citizen, which is also data group 2 of the chip. */
  static final byte[] PORTRAIT = "synthetic-portrait".getBytes(StandardCharsets.UTF_8);

  /** Data group 13 of the test citizen's card. */
  static String personal(String dateOfBirth, String nationality, String dateOfExpiry) {
    return String.format(
        """
        {"documentNumber": "001090000001", "identityNumber": "001090000001",
        "fullName": "NGUYEN VAN TEST", "dateOfBirth": "%s", "sex": "M", "nationality": "%s",
        "permanentAddress": "1 Test Street, Ha Noi", "dateOfExpiry": "%s"}
        """,
        dateOfBirth, nationality, dateOfExpiry);
  }

  /** The chip of the test citizen, as the app reads it (DEC-047). */
  static String chip(String dateOfBirth, String nationality, String dateOfExpiry) {
    String personal = personal(dateOfBirth, nationality, dateOfExpiry);
    Map<Integer, byte[]> groups = groups(personal, PORTRAIT);
    return chipFile(securityObject(groups), groups);
  }

  static String chip() {
    return chip("1990-01-01", "VNM", "2040-01-01");
  }

  static Map<Integer, byte[]> groups(String personal, byte[] portrait) {
    return Map.of(2, portrait, 13, personal.getBytes(StandardCharsets.UTF_8));
  }

  /** The security object that signs the hashes of the groups, in the synthetic form. */
  static String securityObject(Map<Integer, byte[]> groups) {
    Map<String, String> hashes = new LinkedHashMap<>();
    groups.forEach((number, content) -> hashes.put(number.toString(), sha256(content)));
    return Base64.getEncoder()
        .encodeToString(
            Events.JSON.writeValueAsBytes(
                Map.of("hashAlgorithm", "SHA-256", "dataGroups", hashes)));
  }

  static String chipFile(String securityObject, Map<Integer, byte[]> groups) {
    Map<String, String> encoded = new LinkedHashMap<>();
    groups.forEach((number, content) ->
        encoded.put(number.toString(), Base64.getEncoder().encodeToString(content)));
    return Events.JSON.writeValueAsString(
        Map.of("securityObject", securityObject, "dataGroups", encoded));
  }

  static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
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
    if (path.startsWith("/v1/recoveries/")) {
      String recovery = segment(path, 3);
      return files(recovery, recoveries.getOrDefault(recovery, List.of()));
    }
    return provider(path, body);
  }

  /** The signed hashes of the security object that was sent, as the provider reads them. */
  private String chipVerification(String body) {
    if (!authentic) {
      return "{\"authentic\":false}";
    }
    String signed = securityObject(groups(personal("1990-01-01", "VNM", "2040-01-01"), PORTRAIT));
    var sent = Events.JSON.readTree(body).path("data").path("securityObject");
    var object =
        Events.JSON.readTree(
            Base64.getDecoder().decode(sent.isString() ? sent.asString() : signed));
    List<String> groups = new ArrayList<>();
    for (var group : object.get("dataGroups").properties()) {
      groups.add(
          "{\"number\":" + group.getKey() + ",\"hash\":\"" + group.getValue().asString() + "\"}");
    }
    return "{\"authentic\":true,\"hashAlgorithm\":\""
        + object.get("hashAlgorithm").asString()
        + "\",\"dataGroups\":["
        + String.join(",", groups)
        + "]}";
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
      return files(applicationId, capture.kinds());
    }
    if (path.endsWith("/data")) {
      return "{\"version\":1,\"source\":\"CHIP\",\"recordedAt\":\"2026-12-01T00:00:00Z\","
          + "\"values\":{\"identityNumber\":{\"value\":\""
          + accountNumber
          + "\",\"source\":\"CHIP\"}}}";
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

  private String files(String owner, List<String> kinds) {
    List<String> items = new ArrayList<>();
    for (String kind : kinds) {
      items.add(
          "{\"fileId\":\""
              + UUID.nameUUIDFromBytes((owner + kind).getBytes(StandardCharsets.UTF_8))
              + "\",\"kind\":\""
              + kind
              + "\",\"contentType\":\"image/jpeg\",\"sha256\":\""
              + ("PORTRAIT".equals(kind) ? sha256(portraitFile) : "0".repeat(64))
              + "\",\"size\":100,\"uploadedAt\":\"2026-12-01T00:00:00Z\"}");
    }
    return "{\"items\":[" + String.join(",", items) + "],\"nextCursor\":null}";
  }

  private String provider(String path, String body) {
    if (!declined.isEmpty() && path.contains(declined)) {
      return operation("DECLINED", "");
    }
    if (path.endsWith("chip-verifications")) {
      return succeeded(chipVerification(body));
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
      boolean earlier =
          Events.JSON.readTree(body).path("reference").asString("").endsWith(":onboarding");
      return succeeded(
          "{\"score\":" + (earlier ? earlierLikeness : likeness) + ",\"modelVersion\":\"face-1\"}");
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
