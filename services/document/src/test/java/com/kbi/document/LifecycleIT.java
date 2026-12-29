package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** Instances that start wrongly, stop, lose their database or are upgraded. */
class LifecycleIT {
  private static int read(Api api) {
    return api.get("/v1/applications/" + UUID.randomUUID() + "/files", Stack.ekyc()).status();
  }

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  void missingRequiredPropertyStopsTheStart() {
    var settings = Instances.settings("document_config");
    settings.put("document.services.client-secret", "");

    assertThatThrownBy(() -> Instances.start(settings))
        .hasStackTraceContaining("ServiceProperties")
        .hasStackTraceContaining("clientSecret");
  }

  @Test
  @Tag("CFG-003")
  @Tag("CONFIG-05")
  void invalidValuesAreRejected() {
    for (Map.Entry<String, String> invalid :
        Map.of(
                "document.reads-at-once", "0",
                "document.callers.readers", "",
                "document.terms", "classpath:terms/none.yaml",
                "document.security.keycloak.jwk-set-uri", "not a url")
            .entrySet()) {
      var settings = Instances.settings("document_config");
      settings.put(invalid.getKey(), invalid.getValue());

      assertThatThrownBy(() -> Instances.start(settings))
          .as(invalid.getKey())
          .isInstanceOf(RuntimeException.class);
    }
  }

  @Test
  @Tag("CFG-003")
  void termsMayNotChangeUnderTheirVersion(@TempDir Path directory) throws IOException {
    var settings = Instances.settings("document_terms");
    try (var instance = Instances.start(settings)) {
      assertThat(instance.isRunning()).isTrue();
    }
    Path list =
        Files.writeString(
            directory.resolve("terms.yaml"),
            "versions:\n  - version: \"local-1\"\n    file: \"changed.txt\"\n    approver:"
                + " \"someone else\"\n    approvedAt: \"2026-12-29T00:00:00Z\"\n");
    Files.writeString(directory.resolve("changed.txt"), "other words");
    settings.put("document.terms", list.toUri().toString());

    assertThatThrownBy(() -> Instances.start(settings))
        .hasStackTraceContaining("are known with other words");
  }

  @Test
  @Tag("DATA-09")
  void serviceWithAnUntrustedCertificateIsNotSpokenTo(@TempDir Path directory)
      throws IOException, InterruptedException, GeneralSecurityException {
    var handled = new AtomicInteger();
    HttpsServer untrusted = untrustedServer(directory, handled);
    var settings = Instances.settings("document_tls");
    settings.put(
        "document.services.application", "https://localhost:" + untrusted.getAddress().getPort());
    try (var instance = Instances.start(settings)) {
      UUID application = Stack.applicant();

      var answer =
          new Api(Instances.port(instance))
              .upload(
                  Stack.path(application, UUID.randomUUID(), "SELFIE"),
                  Stack.customer(application),
                  "image/jpeg",
                  Stack.jpeg());

      assertThat(answer.status()).isEqualTo(503);
      assertThat(handled).hasValue(0);
    } finally {
      untrusted.stop(0);
    }
  }

  @Test
  @Tag("RESOURCE-005")
  @Tag("RESOURCE-006")
  void stoppingInstanceFinishesItsRequestAndClosesItsConsumers() throws SQLException {
    var settings = Instances.settings("document_shutdown");
    ConfigurableApplicationContext instance = Instances.start(settings);
    var listeners = instance.getBean(KafkaListenerEndpointRegistry.class);
    var consumer = listeners.getListenerContainer("status-changed");
    await().atMost(Duration.ofSeconds(30)).until(() -> !consumer.getAssignedPartitions().isEmpty());
    var api = new Api(Instances.port(instance));
    CompletableFuture<Integer> inFlight;
    CompletableFuture<Void> stopping;
    try (Connection blocker = administrator("document_shutdown");
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table stored_file in access exclusive mode");
      inFlight = CompletableFuture.supplyAsync(() -> read(api));
      var database = Stack.owner("document_shutdown");
      await()
          .atMost(Duration.ofSeconds(4))
          .until(() ->
              database
                      .sql("select count(*) from pg_locks where not granted")
                      .query(Long.class)
                      .single()
                  > 0);
      stopping = CompletableFuture.runAsync(instance::close);
      await().pollDelay(Duration.ofMillis(500)).until(() -> true);
      assertThat(stopping).isNotDone();
      blocker.rollback();
    }

    assertThat(inFlight.join()).isEqualTo(200);
    stopping.join();
    assertThat(consumer.isRunning()).isFalse();
    assertThat(instance.isRunning()).isFalse();
  }

  @Test
  @Tag("OBS-008")
  void readinessFollowsTheDatabase() {
    try (var instance = Instances.start(Instances.settings("document_health"))) {
      var api = new Api(Instances.port(instance));
      assertThat(api.get("/actuator/health/readiness", null).status()).isEqualTo(200);
      var administrator = Stack.owner();
      administrator.sql("alter database document_health allow_connections false").update();
      try {
        administrator
            .sql(
                "select pg_terminate_backend(pid) from pg_stat_activity where datname ="
                    + " 'document_health'")
            .query()
            .listOfRows();

        await()
            .atMost(Duration.ofSeconds(40))
            .until(() -> api.get("/actuator/health/readiness", null).status() == 503);
        assertThat(api.get("/actuator/health/liveness", null).status()).isEqualTo(200);
      } finally {
        administrator.sql("alter database document_health allow_connections true").update();
      }
      await()
          .atMost(Duration.ofSeconds(40))
          .until(() -> api.get("/actuator/health/readiness", null).status() == 200);
    }
  }

  @Test
  @Tag("MIG-002")
  @Tag("MIG-003")
  @Tag("MIG-004")
  void migratingAnExistingDatabaseAgainChangesNothing() {
    var settings = Instances.settings("document_upgrade");
    try (var instance = Instances.start(settings)) {
      assertThat(read(new Api(Instances.port(instance)))).isEqualTo(200);
    }
    Flyway flyway =
        Flyway.configure()
            .dataSource(Stack.url("document_upgrade"), "document", "owner-password")
            .load();

    var result = flyway.migrate();
    flyway.validate();
    try (var instance = Instances.start(settings)) {
      assertThat(instance.isRunning()).isTrue();
    }

    assertThat(result.migrationsExecuted).isZero();
    assertThat(
            Stack.owner("document_upgrade")
                .sql("select count(*) from policy_version")
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  /** A TLS server whose certificate nobody signed. */
  private static HttpsServer untrustedServer(Path directory, AtomicInteger handled)
      throws IOException, InterruptedException, GeneralSecurityException {
    Path store = directory.resolve("server.p12");
    Process keytool =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair",
                "-keyalg",
                "RSA",
                "-dname",
                "CN=localhost",
                "-ext",
                "SAN=dns:localhost",
                "-keystore",
                store.toString(),
                "-storetype",
                "PKCS12",
                "-storepass",
                "test-password",
                "-alias",
                "server")
            .inheritIO()
            .start();
    assertThat(keytool.waitFor()).isZero();
    char[] password = "test-password".toCharArray();
    KeyStore keys = KeyStore.getInstance("PKCS12");
    try (InputStream stored = Files.newInputStream(store)) {
      keys.load(stored, password);
    }
    KeyManagerFactory managers =
        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    managers.init(keys, password);
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(managers.getKeyManagers(), null, null);
    HttpsServer server = HttpsServer.create(new InetSocketAddress("localhost", 0), 0);
    server.setHttpsConfigurator(new HttpsConfigurator(context));
    server.createContext("/", exchange -> handled.incrementAndGet());
    server.start();
    return server;
  }

  private static Connection administrator(String database) throws SQLException {
    Connection connection =
        new DriverManagerDataSource(Stack.url(database), "document", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
