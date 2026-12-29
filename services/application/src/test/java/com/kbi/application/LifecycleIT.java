package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** Instances of the service that start wrongly, stop, lose their database or are upgraded. */
class LifecycleIT {

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  void missingRequiredPropertyStopsTheStart() {
    var settings = Instances.settings("application_config");
    settings.put("application.encryption.fingerprint-key", "");

    assertThatThrownBy(() -> Instances.start(settings))
        .hasStackTraceContaining("ServiceProperties")
        .hasStackTraceContaining("fingerprintKey");
  }

  @Test
  @Tag("CFG-003")
  void invalidValuesAreRejected() {
    for (Map.Entry<String, String> invalid :
        Map.of(
                "application.encryption.keys.[1]", "dG9vIHNob3J0",
                "application.encryption.active-version", "7",
                "application.callers.readers", "",
                "application.security.jwk-set-uri", "not a url")
            .entrySet()) {
      var settings = Instances.settings("application_config");
      settings.put(invalid.getKey(), invalid.getValue());

      assertThatThrownBy(() -> Instances.start(settings))
          .as(invalid.getKey())
          .isInstanceOf(RuntimeException.class);
    }
  }

  @Test
  @Tag("RESOURCE-005")
  @Tag("RESOURCE-006")
  void stoppingInstanceFinishesItsRequestAndClosesItsConsumers() throws SQLException {
    var settings = Instances.settings("application_shutdown");
    ConfigurableApplicationContext instance = Instances.start(settings);
    var listeners = instance.getBean(KafkaListenerEndpointRegistry.class);
    var consumer = listeners.getListenerContainer("status-changed");
    await().atMost(Duration.ofSeconds(30)).until(() -> !consumer.getAssignedPartitions().isEmpty());
    var api = new Api(Instances.port(instance));
    UUID application = UUID.randomUUID();
    CompletableFuture<Integer> inFlight;
    CompletableFuture<Void> stopping;
    try (Connection blocker = administrator("application_shutdown");
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table consent in access exclusive mode");
      inFlight =
          CompletableFuture.supplyAsync(() ->
              api.keyed(
                      Stack.path(application, "consents"),
                      Stack.onboarding(),
                      "k",
                      Stack.consentBody(Stack.PROCESSING, "v1"))
                  .status());
      var database = Stack.owner("application_shutdown");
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

    assertThat(inFlight.join()).isEqualTo(201);
    stopping.join();
    assertThat(consumer.isRunning()).isFalse();
    assertThat(instance.isRunning()).isFalse();
  }

  @Test
  @Tag("OBS-008")
  void readinessFollowsTheDatabase() {
    try (var instance = Instances.start(Instances.settings("application_health"))) {
      var api = new Api(Instances.port(instance));
      assertThat(api.get("/actuator/health/readiness", null).status()).isEqualTo(200);
      var administrator = Stack.owner();
      administrator.sql("alter database application_health allow_connections false").update();
      try {
        administrator
            .sql(
                "select pg_terminate_backend(pid) from pg_stat_activity where datname ="
                    + " 'application_health'")
            .query()
            .listOfRows();

        await()
            .atMost(Duration.ofSeconds(40))
            .until(() -> api.get("/actuator/health/readiness", null).status() == 503);
        assertThat(api.get("/actuator/health/liveness", null).status()).isEqualTo(200);
      } finally {
        administrator.sql("alter database application_health allow_connections true").update();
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
    var settings = Instances.settings("application_upgrade");
    UUID application = UUID.randomUUID();
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      assertThat(
              api.keyed(
                      Stack.path(application, "consents"),
                      Stack.onboarding(),
                      "k",
                      Stack.consentBody(Stack.PROCESSING, "v1"))
                  .status())
          .isEqualTo(201);
    }
    Flyway flyway =
        Flyway.configure()
            .dataSource(Stack.url("application_upgrade"), "application", "owner-password")
            .load();

    var result = flyway.migrate();
    flyway.validate();
    try (var instance = Instances.start(settings)) {
      assertThat(instance.isRunning()).isTrue();
    }

    assertThat(result.migrationsExecuted).isZero();
    assertThat(
            Stack.owner("application_upgrade")
                .sql("select count(*) from consent")
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  private static Connection administrator(String database) throws SQLException {
    Connection connection =
        new DriverManagerDataSource(Stack.url(database), "application", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
