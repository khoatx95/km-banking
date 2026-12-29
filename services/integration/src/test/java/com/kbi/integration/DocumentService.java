package com.kbi.integration;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The part of the document service and of Keycloak that the eKYC adapter uses: a service token and
 * single-use read grants. The document service is not built yet; its contract is recorded in
 * DEC-024.
 */
final class DocumentService {
  static final int IMAGE_BYTES = 200_000;

  private final HttpServer server;
  private final Set<String> used = ConcurrentHashMap.newKeySet();
  final List<String> served = new CopyOnWriteArrayList<>();
  final AtomicInteger tokens = new AtomicInteger();

  DocumentService() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
    server.createContext("/token", this::token);
    server.createContext("/v1/read-grants/", this::content);
    server.start();
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  private void token(HttpExchange exchange) throws IOException {
    String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    // Keycloak adds the audience of document only when it is asked for.
    boolean known =
        form.contains("client_id=integration")
            && form.contains("client_secret=s3cret")
            && form.contains("scope=aud-document");
    tokens.incrementAndGet();
    reply(
        exchange,
        known ? 200 : 401,
        Events.JSON.writeValueAsBytes(Map.of("access_token", "service-token", "expires_in", 300)));
  }

  private void content(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    String grant = path.substring("/v1/read-grants/".length(), path.length() - "/content".length());
    if (!"Bearer service-token".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
      reply(exchange, 401, new byte[0]);
    } else if (!grant.startsWith("grant-") || !used.add(grant)) {
      reply(exchange, 409, new byte[0]);
    } else {
      served.add(grant);
      reply(exchange, 200, new byte[IMAGE_BYTES]);
    }
  }

  private static void reply(HttpExchange exchange, int status, byte[] body) throws IOException {
    exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
    exchange.getResponseBody().write(body);
    exchange.close();
  }
}
