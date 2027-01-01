package com.kbi.audit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.kbi.audit.application.port.in.SignChainUseCase;
import com.kbi.audit.application.port.out.SignatureStore;
import com.kbi.audit.application.port.out.SigningKey;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.tracing.Tracer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The calls to the key service when it is slow, broken or down. */
@SpringBootTest(
    classes = com.kbi.audit.bootstrap.AuditApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class KeyServiceIT {
  private static final Path SIGNATURES = Settings.temporaryDirectory();
  private static final WireMockServer SERVICE = started();

  @Autowired SigningKey key;
  @Autowired CircuitBreaker breaker;
  @Autowired SignChainUseCase signing;
  @Autowired SignatureStore signatures;
  @Autowired Tracer tracer;

  private static WireMockServer started() {
    // The JDK client asks for HTTP/2 on plain connections, which loses the body in WireMock.
    var server =
        new WireMockServer(WireMockConfiguration.options().dynamicPort().http2PlainDisabled(true));
    server.start();
    return server;
  }

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    var settings = Instances.settings("audit_keys", SIGNATURES);
    settings.put("audit.key-service.url", SERVICE.baseUrl());
    settings.put("audit.key-service.connect-timeout", "1s");
    settings.put("audit.key-service.read-timeout", "1s");
    settings.remove("server.port");
    settings.forEach((name, value) -> registry.add(name, () -> value));
  }

  @BeforeEach
  void answering() {
    SERVICE.resetAll();
    breaker.reset();
    login();
    SERVICE.stubFor(
        post(urlEqualTo("/v1/transit/sign/audit-signing"))
            .willReturn(okJson("{\"data\":{\"signature\":\"vault:v1:abc\"}}")));
  }

  @Test
  @Tag("EXT-002")
  @Tag("OBS-004")
  void signatureIsAskedWithTheLoginTokenAndTheTrace() {
    var span = tracer.nextSpan().name("test").start();
    try (var scope = tracer.withSpan(span)) {
      assertThat(key.sign("text")).isEqualTo("vault:v1:abc");
    } finally {
      span.end();
    }

    SERVICE.verify(
        postRequestedFor(urlEqualTo("/v1/auth/approle/login"))
            .withRequestBody(
                equalToJson(
                    "{\"role_id\":\"audit\",\"secret_id\":\"" + Containers.SECRET_ID + "\"}")));
    SERVICE.verify(
        postRequestedFor(urlEqualTo("/v1/transit/sign/audit-signing"))
            .withHeader("X-Vault-Token", equalTo("token-1"))
            .withHeader("Content-Type", matching("application/json.*"))
            .withHeader("traceparent", matching("00-" + span.context().traceId() + "-.*"))
            .withRequestBody(equalToJson("{\"input\":\"dGV4dA==\"}")));
  }

  @Test
  @Tag("EXT-006")
  @Tag("ERR-006")
  void errorsOfTheServiceBecomeTheErrorOfThePort() {
    for (int status : new int[] {400, 403, 500, 503}) {
      SERVICE.stubFor(
          post(urlEqualTo("/v1/transit/sign/audit-signing"))
              .willReturn(aResponse().withStatus(status).withBody("internal detail")));
      breaker.reset();

      assertThatThrownBy(() -> key.sign("text"))
          .as("%s", status)
          .hasMessage("the call to the key service failed");
    }
  }

  @Test
  @Tag("EXT-008")
  void answersThatAreNotWhatWasExpectedAreRefused() {
    for (String body : new String[] {"", "{}", "not json", "{\"data\":{}}"}) {
      SERVICE.stubFor(
          post(urlEqualTo("/v1/transit/sign/audit-signing"))
              .willReturn(
                  aResponse().withHeader("Content-Type", "application/json").withBody(body)));
      breaker.reset();

      assertThatThrownBy(() -> key.sign("text"))
          .as(body)
          .isInstanceOf(RuntimeException.class)
          .hasMessageContaining("key service");
    }
    assertThat(key.verify("text", "made-up")).isFalse();
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceIsGivenUpAfterTheReadTimeout() {
    SERVICE.stubFor(
        post(urlEqualTo("/v1/transit/sign/audit-signing"))
            .willReturn(okJson("{}").withFixedDelay(5000)));
    Instant started = Instant.now();

    assertThatThrownBy(() -> key.sign("text")).hasMessage("the call to the key service failed");

    assertThat(Duration.between(started, Instant.now())).isLessThan(Duration.ofSeconds(4));
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theCircuitOpensAfterFailuresAndClosesAgainLater() {
    SERVICE.stubFor(
        post(urlEqualTo("/v1/auth/approle/login")).willReturn(aResponse().withStatus(500)));
    for (int call = 0; call < 5; call++) {
      assertThatThrownBy(() -> key.sign("text")).hasMessage("the call to the key service failed");
    }
    int calls = SERVICE.getAllServeEvents().size();

    assertThatThrownBy(() -> key.sign("text"))
        .hasMessage("the key service is not being called after failures");
    assertThat(SERVICE.getAllServeEvents()).hasSize(calls);

    login();
    await()
        .atMost(Duration.ofSeconds(45))
        .pollInterval(Duration.ofSeconds(1))
        .ignoreExceptions()
        .until(() -> key.sign("text").equals("vault:v1:abc"));
    assertThat(key.sign("text")).isEqualTo("vault:v1:abc");
    assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
  }

  @Test
  @Tag("JOB-003")
  void dayThatCouldNotBeSignedIsSignedByTheRetry() throws IOException {
    Path today = SIGNATURES.resolve(LocalDate.now(ZoneOffset.UTC) + ".json");
    Files.deleteIfExists(today);
    SERVICE.stubFor(
        post(urlEqualTo("/v1/transit/sign/audit-signing")).willReturn(aResponse().withStatus(503)));

    assertThatThrownBy(signing::signToday).hasMessageContaining("key service");
    assertThat(today).doesNotExist();
    answering();
    signing.signToday();

    assertThat(today).exists();
    assertThat(signatures.all()).hasSize(1);
  }

  @Test
  @Tag("RESOURCE-003")
  void connectionsToTheServiceAreReused() throws IOException {
    Set<Integer> connections = ConcurrentHashMap.newKeySet();
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          connections.add(exchange.getRemoteAddress().getPort());
          answerAsTheService(exchange);
        });
    server.start();
    var settings = Instances.settings("audit_reuse", Settings.temporaryDirectory());
    settings.put("audit.key-service.url", "http://localhost:" + server.getAddress().getPort());
    try (var instance = Instances.start(settings)) {
      SigningKey other = instance.getBean(SigningKey.class);
      for (int call = 0; call < 10; call++) {
        other.sign("text");
      }
    } finally {
      server.stop(0);
    }

    // 20 requests or more went over very few connections.
    assertThat(connections).hasSizeBetween(1, 2);
  }

  @Test
  @Tag("DATA-09")
  void untrustedCertificateIsRefused() throws Exception {
    Path directory = Files.createTempDirectory("audit-tls");
    Path store = directory.resolve("server.p12");
    Path certificate = directory.resolve("server.pem");
    keytool(
        store,
        "-genkeypair",
        "-keyalg",
        "RSA",
        "-keysize",
        "2048",
        "-dname",
        "CN=localhost",
        "-ext",
        "SAN=dns:localhost",
        "-validity",
        "1");
    keytool(store, "-exportcert", "-rfc", "-file", certificate.toString());
    HttpsServer server = secureServer(store);
    var settings = Instances.settings("audit_tls", Settings.temporaryDirectory());
    settings.put("audit.key-service.url", "https://localhost:" + server.getAddress().getPort());
    try {
      try (var instance = Instances.start(settings)) {
        SigningKey untrusting = instance.getBean(SigningKey.class);

        assertThatThrownBy(() -> untrusting.sign("text"))
            .hasStackTraceContaining("SSLHandshakeException");
      }
      settings.put(
          "spring.ssl.bundle.pem.key-service.truststore.certificate", "file:" + certificate);
      settings.put("audit.key-service.ssl-bundle", "key-service");
      try (var instance = Instances.start(settings)) {
        assertThat(instance.getBean(SigningKey.class).sign("text")).isEqualTo("vault:v1:x");
      }
    } finally {
      server.stop(0);
    }
  }

  private static void keytool(Path store, String... arguments)
      throws IOException, InterruptedException {
    var command = new ArrayList<String>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
    command.addAll(List.of(arguments));
    command.addAll(
        List.of(
            "-alias",
            "server",
            "-keystore",
            store.toString(),
            "-storetype",
            "PKCS12",
            "-storepass",
            "changeit"));
    assertThat(new ProcessBuilder(command).inheritIO().start().waitFor()).isZero();
  }

  private static HttpsServer secureServer(Path store) throws Exception {
    KeyStore keys = KeyStore.getInstance(store.toFile(), "changeit".toCharArray());
    KeyManagerFactory managers =
        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    managers.init(keys, "changeit".toCharArray());
    SSLContext tls = SSLContext.getInstance("TLS");
    tls.init(managers.getKeyManagers(), null, null);
    HttpsServer server =
        HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.setHttpsConfigurator(new HttpsConfigurator(tls));
    server.createContext("/", KeyServiceIT::answerAsTheService);
    server.start();
    return server;
  }

  private static void answerAsTheService(HttpExchange exchange) throws IOException {
    exchange.getRequestBody().readAllBytes();
    byte[] answer =
        "{\"auth\":{\"client_token\":\"t\"},\"data\":{\"signature\":\"vault:v1:x\"}}"
            .getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(200, answer.length);
    exchange.getResponseBody().write(answer);
    exchange.close();
  }

  private static void login() {
    SERVICE.stubFor(
        post(urlEqualTo("/v1/auth/approle/login"))
            .willReturn(okJson("{\"auth\":{\"client_token\":\"token-1\"}}")));
  }
}
