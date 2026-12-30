package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.notification.application.model.Delivery;
import com.kbi.notification.application.port.in.ReceiptUseCase;
import com.kbi.notification.application.port.in.StatusUseCase;
import com.kbi.notification.bootstrap.ServiceProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** What a start of the service gives. */
class StartupIT extends Stack {
  @Autowired StatusUseCase statuses;
  @Autowired ReceiptUseCase receipts;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithEveryUseCaseWired() {
    assertThat(statuses).isNotNull();
    assertThat(receipts).isNotNull();
    assertThat(dispatcher).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("notification_app");
    var consumer = listeners.getListenerContainer("status-changed");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(consumer.getAssignedPartitions()).isNotEmpty());
  }

  @Test
  @Tag("START-002")
  void restartOfTheListenersDoesNotStartTheReplay() {
    listeners.stop();
    listeners.start();

    assertThat(listeners.getListenerContainer("status-changed").isRunning()).isTrue();
    assertThat(listeners.getListenerContainer("notification-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.services().integration()).hasHost("localhost");
    assertThat(properties.security().keycloak().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.services().clientId()).isEqualTo("notification");
    assertThat(properties.relaySlot()).isEqualTo("notification_relay");
    assertThat(properties.services().toString()).doesNotContain("secret");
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
            "pk_application_status",
            "pk_message",
            "ix_message_application",
            "pk_delivery_attempt",
            "ix_delivery_attempt_due",
            "pk_push_target",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }

  @Test
  @Tag("START-002")
  void dueMessagesAreSentByTheScheduler() {
    var settings = Instances.settings("notification_scheduler");
    settings.put("notification.jobs.dispatch-interval", "200ms");
    try (var instance = Instances.start(settings)) {
      Applicant applicant = applicant();
      instance
          .getBean(StatusUseCase.class)
          .changed(
              new Delivery(UUID.randomUUID(), applicant.application(), 1),
              "COMPLETED",
              true,
              Instant.now());

      await()
          .atMost(Duration.ofSeconds(20))
          .until(() -> !others().sent(EMAIL, applicant.application()).isEmpty());
    }
  }
}
