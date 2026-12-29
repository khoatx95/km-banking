package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.integration.application.port.in.CoreBankingUseCase;
import com.kbi.integration.application.port.in.EraseExpiredUseCase;
import com.kbi.integration.application.port.in.WatchlistUseCase;
import com.kbi.integration.bootstrap.ServiceProperties;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** What the service starts with: its wiring, its connections, its schema and its trust. */
class StartupIT extends Stack {
  @Autowired WatchlistUseCase watchlist;
  @Autowired CoreBankingUseCase coreBanking;
  @Autowired EraseExpiredUseCase erasure;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithItsUseCasesWired() {
    assertThat(watchlist).isNotNull();
    assertThat(coreBanking).isNotNull();
    assertThat(erasure).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("integration_app");
    var consumer = listeners.getListenerContainer("status-changed");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(consumer.getAssignedPartitions()).isNotEmpty());
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.security().audience()).isEqualTo("integration");
    assertThat(properties.security().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.relaySlot()).isEqualTo("integration_relay");
    assertThat(properties.features()).containsEntry("watchlist-enabled", true);
  }

  @Test
  @Tag("MIG-001")
  @Tag("MIG-005")
  @Tag("MIG-006")
  void migrationsBuildTheSchemaOfAnEmptyDatabaseThatTheServiceUses() {
    assertThat(
            owner()
                .sql("select count(*) from flyway_schema_history where success")
                .query(Long.class)
                .single())
        .isPositive();
    assertThat(
            owner()
                .sql("select indexname from pg_indexes where schemaname = 'public'")
                .query(String.class)
                .list())
        .contains(
            "pk_provider_operation",
            "uk_provider_operation_once",
            "ix_provider_operation_application",
            "pk_provider_callback",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }

  @Test
  @Tag("DATA-09")
  void providerWithAnUntrustedCertificateIsNotSpokenTo(@TempDir Path directory)
      throws IOException, InterruptedException, GeneralSecurityException {
    var handled = new AtomicInteger();
    HttpsServer untrusted = untrustedServer(directory, handled);
    var settings = Instances.settings("integration_tls");
    settings.put(
        "integration.adapters.watchlist.url",
        "https://localhost:" + untrusted.getAddress().getPort() + "/watchlist");
    try (var instance = Instances.start(settings)) {
      var answer =
          new Api(Instances.port(instance))
              .post(
                  SEARCH.path(),
                  token(SEARCH.caller()),
                  SEARCH.body(UUID.randomUUID(), "tls-" + UUID.randomUUID()));

      assertThat(answer.status()).as(answer.body()).isEqualTo(503);
      assertThat(handled).hasValue(0);
    } finally {
      untrusted.stop(0);
    }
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
}
