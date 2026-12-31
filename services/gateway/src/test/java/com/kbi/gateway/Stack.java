package com.kbi.gateway;

import com.kbi.gateway.bootstrap.GatewayApplication;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The gateway with two routed services over TLS. The limits are high here, so that the tests of one
 * address do not meet them; the limit tests set the real ones.
 */
@SpringBootTest(
    classes = GatewayApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "management.server.port=0",
      "gateway.limits.requests=100000",
      "gateway.limits.passwords=100000",
      "gateway.calls.step-timeout=2s",
      "gateway.calls.file-timeout=10s",
      "gateway.calls.breaker-open=1s",
      "management.opentelemetry.tracing.export.otlp.enabled=false",
      "management.otlp.metrics.export.enabled=false"
    })
abstract class Stack {
  static final Upstream APP = new Upstream();
  static final Upstream CONSOLE = new Upstream();
  static final HttpClient CLIENT =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  @LocalServerPort int port;
  @LocalManagementPort int managementPort;

  @DynamicPropertySource
  static void upstreams(DynamicPropertyRegistry registry) {
    registry.add("gateway.upstreams.app", APP::url);
    registry.add("gateway.upstreams.console", CONSOLE::url);
    registry.add("gateway.upstreams.ssl-bundle", () -> "platform");
    registry.add(
        "spring.ssl.bundle.pem.platform.truststore.certificate",
        () -> "file:" + Upstream.authorities(APP, CONSOLE));
  }

  @AfterEach
  void repairUpstreams() {
    APP.reset();
    CONSOLE.reset();
  }

  URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }

  HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(uri(path));
  }

  static HttpResponse<String> send(HttpRequest.Builder request) {
    try {
      return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(stopped);
    }
  }

  HttpResponse<String> get(String path) {
    return send(request(path).GET());
  }

  HttpResponse<String> post(String path, String body) {
    return send(
        request(path)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)));
  }
}
