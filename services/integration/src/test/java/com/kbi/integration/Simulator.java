package com.kbi.integration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import tools.jackson.databind.JsonNode;

/** The provider simulator of the local stack, as a container, and its controls. */
final class Simulator {
  static final String CREDENTIAL = "test-credential";

  private static final GenericContainer<?> CONTAINER = start(Map.of());

  private Simulator() {}

  /** A simulator of its own, for a test that needs other settings. */
  static GenericContainer<?> start(Map<String, String> environment) {
    var image =
        new ImageFromDockerfile("kbi-test/simulator", false)
            .withFileFromPath(".", Path.of("../../deploy/local/simulator"));
    GenericContainer<?> container =
        new GenericContainer<>(image)
            .withEnv("SIMULATOR_CREDENTIALS", CREDENTIAL)
            .withEnv(environment)
            .withExposedPorts(8443)
            .waitingFor(Wait.forHttp("/health").withStartupTimeout(Duration.ofMinutes(2)));
    container.start();
    return container;
  }

  static String url() {
    return url(CONTAINER);
  }

  static String url(GenericContainer<?> container) {
    return "http://" + container.getHost() + ":" + container.getMappedPort(8443);
  }

  /** The next requests of the path get the fault. */
  static void fault(String path, int count, Map<String, Object> fault) {
    Map<String, Object> body = new LinkedHashMap<>(fault);
    body.put("path", path);
    body.put("count", count);
    send("POST", "/_control/faults", Events.JSON.writeValueAsString(body));
  }

  /** The requests received for the reference. */
  static List<JsonNode> requests(String reference) {
    List<JsonNode> found = new ArrayList<>();
    for (JsonNode request : read().get("requests")) {
      if (request.get("reference").asString().equals(reference)) {
        found.add(request);
      }
    }
    return found;
  }

  static void reset() {
    send("DELETE", "/_control", "");
  }

  private static JsonNode read() {
    return Events.JSON.readTree(send("GET", "/_control/requests", ""));
  }

  private static String send(String method, String path, String body) {
    var request =
        HttpRequest.newBuilder(URI.create(url() + path))
            .method(method, HttpRequest.BodyPublishers.ofString(body))
            .build();
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request, HttpResponse.BodyHandlers.ofString()).body();
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}
