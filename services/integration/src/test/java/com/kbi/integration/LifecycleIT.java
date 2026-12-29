package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** Instances of the service that start wrongly, stop, lose their database or are upgraded. */
class LifecycleIT {

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  void missingRequiredPropertyStopsTheStart() {
    var settings = Instances.settings("integration_config");
    settings.put("integration.security.jwk-set-uri", "");

    assertThatThrownBy(() -> Instances.start(settings))
        .hasStackTraceContaining("ServiceProperties")
        .hasStackTraceContaining("jwkSetUri");
  }

  @Test
  @Tag("CFG-003")
  void invalidValuesAreRejected() {
    for (Map.Entry<String, String> invalid :
        Map.of(
                "integration.adapters.telco.provider", "unknown",
                "integration.adapters.email.provider", "smtp",
                "integration.adapters.push.rate-per-second", "0",
                "integration.security.jwk-set-uri", "not a url",
                "integration.document.url", "")
            .entrySet()) {
      var settings = Instances.settings("integration_config");
      settings.put(invalid.getKey(), invalid.getValue());

      assertThatThrownBy(() -> Instances.start(settings))
          .as(invalid.getKey())
          .isInstanceOf(RuntimeException.class);
    }
  }

  @Test
  @Tag("RESOURCE-005")
  @Tag("RESOURCE-006")
  void stoppingInstanceFinishesItsRequestAndClosesItsConsumers() {
    var settings = Instances.settings("integration_shutdown");
    ConfigurableApplicationContext instance = Instances.start(settings);
    var listeners = instance.getBean(KafkaListenerEndpointRegistry.class);
    var consumer = listeners.getListenerContainer("status-changed");
    await().atMost(Duration.ofSeconds(30)).until(() -> !consumer.getAssignedPartitions().isEmpty());
    var api = new Api(Instances.port(instance));
    UUID application = UUID.randomUUID();
    Simulator.fault("watchlist/search", 1, Map.of("delayMs", 1500));
    CompletableFuture<Integer> inFlight =
        CompletableFuture.supplyAsync(() ->
            api.post(
                    Stack.SEARCH.path(),
                    Stack.token(Stack.SEARCH.caller()),
                    Stack.SEARCH.body(application, "shutdown-1"))
                .status());
    await().atMost(Duration.ofSeconds(10)).until(() -> !Simulator.requests("shutdown-1").isEmpty());

    CompletableFuture<Void> stopping = CompletableFuture.runAsync(instance::close);

    assertThat(inFlight.join()).isEqualTo(200);
    stopping.join();
    assertThat(consumer.isRunning()).isFalse();
    assertThat(instance.isRunning()).isFalse();
  }

  @Test
  @Tag("OBS-008")
  void readinessFollowsTheDatabase() {
    try (var instance = Instances.start(Instances.settings("integration_health"))) {
      var api = new Api(Instances.port(instance));
      assertThat(api.get("/actuator/health/readiness", null).status()).isEqualTo(200);
      var administrator = Stack.owner();
      administrator.sql("alter database integration_health allow_connections false").update();
      try {
        administrator
            .sql(
                "select pg_terminate_backend(pid) from pg_stat_activity where datname ="
                    + " 'integration_health'")
            .query()
            .listOfRows();

        await()
            .atMost(Duration.ofSeconds(40))
            .until(() -> api.get("/actuator/health/readiness", null).status() == 503);
        assertThat(api.get("/actuator/health/liveness", null).status()).isEqualTo(200);
      } finally {
        administrator.sql("alter database integration_health allow_connections true").update();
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
    var settings = Instances.settings("integration_upgrade");
    UUID application = UUID.randomUUID();
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      assertThat(
              api.post(
                      Stack.SEARCH.path(),
                      Stack.token(Stack.SEARCH.caller()),
                      Stack.SEARCH.body(application, "upgrade-1"))
                  .status())
          .isEqualTo(200);
    }
    Flyway flyway =
        Flyway.configure()
            .dataSource(Stack.url("integration_upgrade"), "integration", "owner-password")
            .load();

    var result = flyway.migrate();
    flyway.validate();
    try (var instance = Instances.start(settings)) {
      assertThat(instance.isRunning()).isTrue();
    }

    assertThat(result.migrationsExecuted).isZero();
    assertThat(
            Stack.owner("integration_upgrade")
                .sql("select count(*) from provider_operation")
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }
}
