package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.gateway.bootstrap.GatewayApplication;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** A routed service is called only with a certificate of the local authority (NFR-006). */
@SpringBootTest(
    classes = GatewayApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "management.server.port=0",
      "management.opentelemetry.tracing.export.otlp.enabled=false",
      "management.otlp.metrics.export.enabled=false"
    })
class TrustIT {
  private static final Upstream TRUSTED = new Upstream();
  private static final Upstream STRANGER = new Upstream();

  @LocalServerPort int port;

  @DynamicPropertySource
  static void upstreams(DynamicPropertyRegistry registry) {
    registry.add("gateway.upstreams.app", TRUSTED::url);
    registry.add("gateway.upstreams.console", STRANGER::url);
    registry.add("gateway.upstreams.ssl-bundle", () -> "platform");
    registry.add(
        "spring.ssl.bundle.pem.platform.truststore.certificate",
        () -> "file:" + TRUSTED.certificate);
  }

  private int status(String path) throws IOException, InterruptedException {
    try (var client = HttpClient.newHttpClient()) {
      var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
      return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
  }

  @Test
  @Tag("DATA-09")
  void serviceWithAnotherCertificateGetsNothing() throws IOException, InterruptedException {
    assertThat(status("/console/a")).isEqualTo(503);
    assertThat(STRANGER.received).isEmpty();
    assertThat(status("/api/v1/a")).isEqualTo(200);
  }
}
