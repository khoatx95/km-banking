package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** Instances of the service that start wrongly, stop, lose their database or are upgraded. */
class LifecycleIT {

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  void missingRequiredPropertyStopsTheStart() {
    var settings = settings("audit_config");
    settings.put("audit.key-service.secret-id", "");

    assertThatThrownBy(() -> Instances.start(settings))
        .hasStackTraceContaining("AuditProperties")
        .hasStackTraceContaining("secretId");
  }

  @Test
  @Tag("CFG-003")
  void invalidValuesAreRejected() {
    for (Map.Entry<String, String> invalid :
        Map.of(
                "audit.key-service.read-timeout", "soon",
                "audit.sources", "",
                "audit.security.jwk-set-uri", "not a url")
            .entrySet()) {
      var settings = settings("audit_config");
      settings.put(invalid.getKey(), invalid.getValue());

      assertThatThrownBy(() -> Instances.start(settings))
          .as(invalid.getKey())
          .isInstanceOf(RuntimeException.class);
    }
  }

  @Test
  @Tag("CFG-006")
  @Tag("CFG-007")
  void theSearchIsOffUnlessItIsTurnedOn() {
    var settings = settings("audit_features");
    settings.remove("audit.features.search-enabled");

    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      var answer = api.get("/v1/audit-entries", Stack.auditor());

      assertThat(answer.status()).isEqualTo(404);
      assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    }
  }

  @Test
  @Tag("RESOURCE-005")
  @Tag("RESOURCE-006")
  void stoppingInstanceFinishesItsRequestAndClosesItsConsumers() throws SQLException {
    var settings = settings("audit_shutdown");
    ConfigurableApplicationContext instance = Instances.start(settings);
    var listeners = instance.getBean(KafkaListenerEndpointRegistry.class);
    var recorder = listeners.getListenerContainer("audit-recorded");
    await().atMost(Duration.ofSeconds(30)).until(() -> !recorder.getAssignedPartitions().isEmpty());
    var api = new Api(Instances.port(instance));
    CompletableFuture<Integer> inFlight;
    CompletableFuture<Void> stopping;
    try (Connection blocker = administrator("audit_shutdown");
        Statement statement = blocker.createStatement()) {
      statement.execute("select * from chain_head for update");
      inFlight =
          CompletableFuture.supplyAsync(
              () -> api.get("/v1/audit-entries", Stack.auditor()).status());
      var database = client("audit_shutdown");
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
    assertThat(recorder.isRunning()).isFalse();
    assertThat(instance.isRunning()).isFalse();
  }

  @Test
  @Tag("OBS-008")
  void readinessFollowsTheDatabase() {
    try (var instance = Instances.start(settings("audit_health"))) {
      var api = new Api(Instances.port(instance));
      assertThat(api.get("/actuator/health/readiness", null).status()).isEqualTo(200);
      var administrator = client("audit");
      administrator.sql("alter database audit_health allow_connections false").update();
      try {
        administrator
            .sql(
                "select pg_terminate_backend(pid) from pg_stat_activity where datname ="
                    + " 'audit_health'")
            .query()
            .listOfRows();

        await()
            .atMost(Duration.ofSeconds(40))
            .until(() -> api.get("/actuator/health/readiness", null).status() == 503);
        assertThat(api.get("/actuator/health/liveness", null).status()).isEqualTo(200);
      } finally {
        administrator.sql("alter database audit_health allow_connections true").update();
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
    var settings = settings("audit_upgrade");
    try (var instance = Instances.start(settings)) {
      instance.getBean(com.kbi.audit.application.port.in.VerifyChainUseCase.class).verify();
    }
    var database = client("audit_upgrade");
    long entries = database.sql("select count(*) from audit_entry").query(Long.class).single();
    assertThat(entries).isPositive();
    Flyway flyway =
        Flyway.configure().dataSource(url("audit_upgrade"), "audit", "owner-password").load();

    var result = flyway.migrate();
    flyway.validate();
    try (var instance = Instances.start(settings)) {
      assertThat(instance.isRunning()).isTrue();
    }

    assertThat(result.migrationsExecuted).isZero();
    assertThat(database.sql("select count(*) from audit_entry").query(Long.class).single())
        .isEqualTo(entries);
  }

  private static Map<String, String> settings(String database) {
    var settings = Instances.settings(database, Settings.temporaryDirectory());
    settings.put("spring.kafka.consumer.auto-offset-reset", "latest");
    return settings;
  }

  private static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/audit?", "/" + database + "?");
  }

  private static JdbcClient client(String database) {
    return JdbcClient.create(new DriverManagerDataSource(url(database), "audit", "owner-password"));
  }

  private static Connection administrator(String database) throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url(database), "audit", "owner-password").getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
