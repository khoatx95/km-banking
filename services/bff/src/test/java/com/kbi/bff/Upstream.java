package com.kbi.bff;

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
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** A service that owns steps, over TLS, which notes what arrives. Tests set its answers. */
final class Upstream {
  /** A request that arrived; the body as its length and digest. */
  record Received(
      String method,
      String path,
      String query,
      Map<String, String> headers,
      long length,
      String digest) {}

  private static final byte[] DEFAULT = "{\"from\":\"owner\"}".getBytes(StandardCharsets.UTF_8);
  private static final char[] PASSWORD = "test-only-password".toCharArray();

  final List<Received> received = new CopyOnWriteArrayList<>();
  final AtomicLong bytes = new AtomicLong();
  volatile int status = 200;
  volatile long delayMillis;
  volatile byte[] answer = DEFAULT.clone();
  volatile String contentType = "application/json";
  volatile Map<String, String> answerHeaders = Map.of();

  /** Answers for single paths, which win over {@link #answer}. */
  final Map<String, byte[]> answers = new ConcurrentHashMap<>();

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
    bytes.set(0);
    status = 200;
    delayMillis = 0;
    answer = DEFAULT.clone();
    contentType = "application/json";
    answerHeaders = Map.of();
    answers.clear();
  }

  private void handle(HttpExchange exchange) throws IOException {
    MessageDigest digest = digest();
    long length = 0;
    try (InputStream body = exchange.getRequestBody()) {
      byte[] buffer = new byte[8192];
      for (int read = body.read(buffer); read >= 0; read = body.read(buffer)) {
        digest.update(buffer, 0, read);
        length += read;
        bytes.addAndGet(read);
      }
    }
    Map<String, String> headers =
        exchange.getRequestHeaders().entrySet().stream()
            .collect(
                Collectors.toMap(
                    entry -> entry.getKey().toLowerCase(Locale.ROOT),
                    entry -> String.join(",", entry.getValue())));
    received.add(
        new Received(
            exchange.getRequestMethod(),
            exchange.getRequestURI().getRawPath(),
            String.valueOf(exchange.getRequestURI().getRawQuery()),
            headers,
            length,
            HexFormat.of().formatHex(digest.digest())));
    pause();
    if (status == 0) {
      // The connection ends without an answer.
      exchange.close();
      return;
    }
    byte[] content = answers.getOrDefault(exchange.getRequestURI().getRawPath(), answer);
    exchange.getResponseHeaders().add("Content-Type", contentType);
    answerHeaders.forEach(exchange.getResponseHeaders()::add);
    exchange.sendResponseHeaders(status, content.length == 0 ? -1 : content.length);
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

  static String hash(byte[] content) {
    return HexFormat.of().formatHex(digest().digest(content));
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
