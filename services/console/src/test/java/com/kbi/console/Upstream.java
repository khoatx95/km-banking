package com.kbi.console;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** A called service or Keycloak, over TLS, which notes what arrives. Tests set its answers. */
final class Upstream {
  /** A request that arrived. */
  record Received(
      String method, String path, String query, Map<String, String> headers, String body) {}

  /** What goes back. */
  record Reply(int status, String contentType, String content) {
    static Reply json(int status, String body) {
      return new Reply(status, "application/json", body);
    }
  }

  private static final char[] PASSWORD = "test-only-password".toCharArray();

  final List<Received> received = new CopyOnWriteArrayList<>();
  volatile long delayMillis;

  /** The ports of the callers' ends of the connections. */
  final Set<Integer> peers = ConcurrentHashMap.newKeySet();

  /** How a request is answered; tests replace it. */
  volatile Function<Received, Reply> responder = request -> Reply.json(200, "{}");

  /** The certificate that signed the listener, as PEM. */
  final Path certificate;

  private final HttpsServer server;

  Upstream() {
    try {
      Path directory = Files.createTempDirectory("upstream");
      Path store = directory.resolve("keys.p12");
      certificate = directory.resolve("ca.pem");
      keytool(
          "-genkeypair",
          "-keyalg",
          "EC",
          "-alias",
          "stub",
          "-dname",
          "CN=localhost",
          "-ext",
          "SAN=dns:localhost",
          "-validity",
          "2",
          "-keystore",
          store.toString(),
          "-storepass",
          new String(PASSWORD));
      keytool(
          "-exportcert",
          "-rfc",
          "-alias",
          "stub",
          "-file",
          certificate.toString(),
          "-keystore",
          store.toString(),
          "-storepass",
          new String(PASSWORD));
      server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      server.setHttpsConfigurator(new HttpsConfigurator(context(store)));
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (GeneralSecurityException failed) {
      throw new IllegalStateException(failed);
    }
    server.createContext("/", this::handle);
    server.setExecutor(Executors.newCachedThreadPool());
    server.start();
  }

  /** One file with the certificates of the given services. */
  static Path authorities(Upstream... services) {
    try {
      StringBuilder all = new StringBuilder();
      for (Upstream service : services) {
        all.append(Files.readString(service.certificate));
      }
      Path file = Files.createTempFile("authorities", ".pem");
      Files.writeString(file, all);
      return file;
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
  }

  String url() {
    return "https://localhost:" + server.getAddress().getPort();
  }

  Received last() {
    return received.get(received.size() - 1);
  }

  void reset() {
    received.clear();
    delayMillis = 0;
    responder = request -> Reply.json(200, "{}");
  }

  /** The requests to the path. */
  List<Received> to(String path) {
    return received.stream().filter(request -> request.path().equals(path)).toList();
  }

  private void handle(HttpExchange exchange) throws IOException {
    String body;
    try (InputStream content = exchange.getRequestBody()) {
      body = new String(content.readAllBytes(), StandardCharsets.UTF_8);
    }
    Map<String, String> headers =
        exchange.getRequestHeaders().entrySet().stream()
            .collect(
                Collectors.toMap(
                    entry -> entry.getKey().toLowerCase(Locale.ROOT),
                    entry -> String.join(",", entry.getValue())));
    var request =
        new Received(
            exchange.getRequestMethod(),
            exchange.getRequestURI().getRawPath(),
            String.valueOf(exchange.getRequestURI().getRawQuery()),
            headers,
            body);
    received.add(request);
    peers.add(exchange.getRemoteAddress().getPort());
    pause();
    Reply reply = responder.apply(request);
    if (reply.status() == 0) {
      // The connection ends without an answer.
      exchange.close();
      return;
    }
    byte[] content = reply.content().getBytes(StandardCharsets.ISO_8859_1);
    exchange.getResponseHeaders().add("Content-Type", reply.contentType());
    exchange.sendResponseHeaders(reply.status(), content.length == 0 ? -1 : content.length);
    exchange.getResponseBody().write(content);
    exchange.close();
  }

  private void pause() {
    try {
      Thread.sleep(delayMillis);
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
    }
  }

  static MessageDigest digest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (GeneralSecurityException missing) {
      throw new IllegalStateException(missing);
    }
  }

  private static SSLContext context(Path store) throws IOException, GeneralSecurityException {
    KeyStore keys = KeyStore.getInstance("PKCS12");
    try (InputStream read = Files.newInputStream(store)) {
      keys.load(read, PASSWORD);
    }
    KeyManagerFactory managers =
        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    managers.init(keys, PASSWORD);
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(managers.getKeyManagers(), null, null);
    return context;
  }

  private static void keytool(String... arguments) throws IOException {
    var command = new java.util.ArrayList<String>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
    command.addAll(List.of(arguments));
    Process process = new ProcessBuilder(command).inheritIO().start();
    try {
      if (process.waitFor() != 0) {
        throw new IllegalStateException("keytool failed");
      }
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(stopped);
    }
  }
}
