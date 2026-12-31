package com.kbi.bff;

import com.kbi.bff.bootstrap.BffApplication;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The service with the four services that own the steps and a token endpoint, all over TLS. The
 * token endpoint gives the same token to every audience it is asked for, named after the request.
 */
@SpringBootTest(
    classes = BffApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "bff.services.client-secret=test-only-secret",
      "bff.calls.step-timeout=2s",
      "bff.calls.file-timeout=10s",
      "management.opentelemetry.tracing.export.otlp.enabled=false",
      "management.otlp.metrics.export.enabled=false"
    })
abstract class Stack {
  static final Upstream ONBOARDING = new Upstream();
  static final Upstream IDENTITY = new Upstream();
  static final Upstream DOCUMENT = new Upstream();
  static final Upstream NOTIFICATION = new Upstream();
  static final Upstream KEYCLOAK = new Upstream();
  static final HttpClient CLIENT =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  static final String ID = "0f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";
  static final String OTHER_ID = "0f0e3a52-6c77-4b57-9d8b-51a5d0b1f002";
  static final String APP_TOKEN = "Bearer step-token-of-the-app";
  static final String OWN_TOKEN = "Bearer own-token-of-bff";

  @LocalServerPort int port;

  @DynamicPropertySource
  static void services(DynamicPropertyRegistry registry) {
    registry.add("bff.services.onboarding", ONBOARDING::url);
    registry.add("bff.services.identity", IDENTITY::url);
    registry.add("bff.services.document", DOCUMENT::url);
    registry.add("bff.services.notification", NOTIFICATION::url);
    registry.add("bff.services.token-uri", () -> KEYCLOAK.url() + "/token");
    registry.add("bff.services.ssl-bundle", () -> "platform");
    registry.add(
        "spring.ssl.bundle.pem.platform.truststore.certificate",
        () ->
            "file:" + Upstream.authorities(ONBOARDING, IDENTITY, DOCUMENT, NOTIFICATION, KEYCLOAK));
  }

  @BeforeEach
  void tokens() {
    KEYCLOAK.answer =
        "{\"access_token\":\"own-token-of-bff\",\"expires_in\":30}"
            .getBytes(StandardCharsets.UTF_8);
  }

  @AfterEach
  void repair() {
    ONBOARDING.reset();
    IDENTITY.reset();
    DOCUMENT.reset();
    NOTIFICATION.reset();
    KEYCLOAK.reset();
  }

  URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }

  HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(uri(path));
  }

  /** A request of a customer step, with the step token. */
  HttpRequest.Builder customer(String path) {
    return request(path).header("Authorization", APP_TOKEN);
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

  static HttpRequest.Builder json(HttpRequest.Builder request, String method, String body) {
    return request
        .header("Content-Type", "application/json")
        .method(method, HttpRequest.BodyPublishers.ofString(body));
  }
}
