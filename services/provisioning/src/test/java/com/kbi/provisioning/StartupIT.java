package com.kbi.provisioning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.provisioning.application.port.in.ClosureUseCase;
import com.kbi.provisioning.application.port.in.ProvisionUseCase;
import com.kbi.provisioning.bootstrap.ServiceProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** The context, its connections, its properties and the migrated schema. */
class StartupIT extends Stack {
  @Autowired ClosureUseCase closure;
  @Autowired ProvisionUseCase provisioning;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithEveryUseCaseWired() {
    assertThat(provisioning).isNotNull();
    assertThat(closure).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("provisioning_app");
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
    assertThat(listeners.getListenerContainer("provisioning-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.services().integration()).hasHost("localhost");
    assertThat(properties.security().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.services().clientId()).isEqualTo("provisioning");
    assertThat(properties.relaySlot()).isEqualTo("provisioning_relay");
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
            "pk_provisioning_request",
            "pk_provisioning_attempt",
            "pk_application_proof",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }
}
