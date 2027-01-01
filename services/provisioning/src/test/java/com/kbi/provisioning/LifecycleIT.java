package com.kbi.provisioning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.application.port.in.ClosureUseCase;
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
    return api.post("/v1/dead-letter-replays", Stack.operator(), "").status();
  }

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  void missingRequiredPropertyStopsTheStart() {
    var settings = Instances.settings("provisioning_config");
    settings.put("provisioning.services.client-secret", "");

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
                "provisioning.services.application", "not a url",
                "provisioning.services.integration", "",
                "provisioning.security.jwk-set-uri", "not a url")
            .entrySet()) {
      var settings = Instances.settings("provisioning_config");
      settings.put(invalid.getKey(), invalid.getValue());

      assertThatThrownBy(() -> Instances.start(settings))
          .as(invalid.getKey())
          .isInstanceOf(RuntimeException.class);
    }
  }

  @Test
  @Tag("DATA-09")
  void serviceWithAnUntrustedCertificateIsNotSpokenTo(@TempDir Path directory)
      throws IOException, InterruptedException, GeneralSecurityException {
    var handled = new AtomicInteger();
    HttpsServer untrusted = untrustedServer(directory, handled);
    var settings = Instances.settings("provisioning_tls");
    settings.put(
        "provisioning.services.application",
        "https://localhost:" + untrusted.getAddress().getPort());
    settings.put(
        "provisioning.services.integration",
        "https://localhost:" + untrusted.getAddress().getPort());
    try (var instance = Instances.start(settings)) {
      UUID application = UUID.randomUUID();

      instance
          .getBean(ClosureUseCase.class)
          .close(new Delivery(UUID.randomUUID(), application, 1), UUID.randomUUID());

      assertThat(handled).hasValue(0);
      assertThat(
              Stack.owner("provisioning_tls")
                  .sql("select count(*) from outbox_event where topic like 'provisioning.account%'")
                  .query(Long.class)
                  .single())
          .isZero();
    } finally {
      untrusted.stop(0);
    }
  }

  @Test
  @Tag("RESOURCE-005")
  @Tag("RESOURCE-006")
  void stoppingInstanceFinishesItsRequestAndClosesItsConsumers() throws SQLException {
    var settings = Instances.settings("provisioning_shutdown");
    ConfigurableApplicationContext instance = Instances.start(settings);
    var listeners = instance.getBean(KafkaListenerEndpointRegistry.class);
    var consumer = listeners.getListenerContainer("status-changed");
    await().atMost(Duration.ofSeconds(30)).until(() -> !consumer.getAssignedPartitions().isEmpty());
    var api = new Api(Instances.port(instance));
    CompletableFuture<Integer> inFlight;
    CompletableFuture<Void> stopping;
    try (Connection blocker = administrator("provisioning_shutdown");
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table outbox_event in access exclusive mode");
      inFlight = CompletableFuture.supplyAsync(() -> read(api));
      var database = Stack.owner("provisioning_shutdown");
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

    assertThat(inFlight.join()).isIn(202, 503);
    stopping.join();
    assertThat(consumer.isRunning()).isFalse();
    assertThat(instance.isRunning()).isFalse();
  }

  @Test
  @Tag("OBS-008")
  void readinessFollowsTheDatabase() {
    try (var instance = Instances.start(Instances.settings("provisioning_health"))) {
      var api = new Api(Instances.port(instance));
      assertThat(api.get("/actuator/health/readiness", null).status()).isEqualTo(200);
      var administrator = Stack.owner();
      administrator.sql("alter database provisioning_health allow_connections false").update();
      try {
        administrator
            .sql(
                "select pg_terminate_backend(pid) from pg_stat_activity where datname ="
                    + " 'provisioning_health'")
            .query()
            .listOfRows();

        await()
            .atMost(Duration.ofSeconds(40))
            .until(() -> api.get("/actuator/health/readiness", null).status() == 503);
        assertThat(api.get("/actuator/health/liveness", null).status()).isEqualTo(200);
      } finally {
        administrator.sql("alter database provisioning_health allow_connections true").update();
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
    var settings = Instances.settings("provisioning_upgrade");
    try (var instance = Instances.start(settings)) {
      assertThat(read(new Api(Instances.port(instance)))).isEqualTo(202);
    }
    Flyway flyway =
        Flyway.configure()
            .dataSource(Stack.url("provisioning_upgrade"), "provisioning", "owner-password")
            .load();

    var result = flyway.migrate();
    flyway.validate();
    try (var instance = Instances.start(settings)) {
      assertThat(instance.isRunning()).isTrue();
    }

    assertThat(result.migrationsExecuted).isZero();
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
        new DriverManagerDataSource(Stack.url(database), "provisioning", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
