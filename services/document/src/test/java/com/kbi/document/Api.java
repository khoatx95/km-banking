package com.kbi.document;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** Calls the REST interface of a running service. */
final class Api {
  private final HttpClient client = HttpClient.newHttpClient();
  private final int port;

  Api(int port) {
    this.port = port;
  }

  Answer get(String path, @Nullable String token) {
    return send("GET", path, token, null, "application/json");
  }

  Answer post(String path, @Nullable String token, String body) {
    return send("POST", path, token, body, "application/json");
  }

  /** A POST with an idempotency key; a null key sends none. */
  Answer keyed(String path, @Nullable String token, @Nullable String key, String body) {
    return send("POST", path, token, body, "application/json", key);
  }

  Answer send(
      String method,
      String path,
      @Nullable String token,
      @Nullable String body,
      String contentType) {
    return send(method, path, token, body, contentType, null);
  }

  private Answer send(
      String method,
      String path,
      @Nullable String token,
      @Nullable String body,
      String contentType,
      @Nullable String key) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (body != null || !"application/json".equals(contentType)) {
      request.header("Content-Type", contentType);
    }
    if (key != null) {
      request.header("Idempotency-Key", key);
    }
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return exchange(request.build());
  }

  /** A PUT of the bytes of a file. */
  Answer upload(String path, @Nullable String token, String contentType, byte[] content) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .header("Content-Type", contentType)
            .PUT(HttpRequest.BodyPublishers.ofByteArray(content));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return exchange(request.build());
  }

  /** A GET of bytes. */
  HttpResponse<byte[]> download(String path, @Nullable String token) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET();
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    try {
      return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  private Answer exchange(HttpRequest request) {
    try {
      return new Answer(client.send(request, HttpResponse.BodyHandlers.ofString()));
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  /** A response. */
  record Answer(HttpResponse<String> response) {
    int status() {
      return response.statusCode();
    }

    String body() {
      return response.body();
    }

    String header(String name) {
      return response.headers().firstValue(name).orElse("");
    }

    JsonNode json() {
      return Events.JSON.readTree(response.body());
    }
  }
}
