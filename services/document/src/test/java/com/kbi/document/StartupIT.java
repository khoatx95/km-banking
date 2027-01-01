package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.document.application.port.in.FileUseCase;
import com.kbi.document.application.port.in.GrantUseCase;
import com.kbi.document.application.port.in.SigningUseCase;
import com.kbi.document.bootstrap.ServiceProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** The context, its connections, its properties and the migrated schema. */
class StartupIT extends Stack {
  @Autowired FileUseCase files;
  @Autowired GrantUseCase grants;
  @Autowired SigningUseCase signings;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithEveryUseCaseWired() {
    assertThat(files).isNotNull();
    assertThat(grants).isNotNull();
    assertThat(signings).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("document_app");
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
    assertThat(listeners.getListenerContainer("document-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.callers().readers()).containsExactly("ekyc", "review");
    assertThat(properties.security().keycloak().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.services().clientId()).isEqualTo("document");
    assertThat(properties.relaySlot()).isEqualTo("document_relay");
    assertThat(properties.services().toString()).doesNotContain("secret");
    assertThat(properties.keyService().toString())
        .doesNotContain(properties.keyService().secretId());
    assertThat(properties.store().toString()).doesNotContain(properties.store().secretKey());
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
            "pk_stored_file",
            "ix_stored_file_application",
            "pk_application_key",
            "pk_read_grant",
            "pk_signing",
            "uk_signing_operation",
            "ix_signing_confirmed",
            "pk_policy_version",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }
}
