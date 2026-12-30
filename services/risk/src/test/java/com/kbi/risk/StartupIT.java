package com.kbi.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.risk.application.port.in.CommandUseCase;
import com.kbi.risk.application.port.in.DecisionDetailsUseCase;
import com.kbi.risk.bootstrap.ServiceProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** The context, its connections, its properties and the migrated schema. */
class StartupIT extends Stack {
  @Autowired CommandUseCase commands;
  @Autowired DecisionDetailsUseCase decisions;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithEveryUseCaseWired() {
    assertThat(commands).isNotNull();
    assertThat(decisions).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("risk_app");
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
    assertThat(listeners.getListenerContainer("risk-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.callers().decisions()).containsExactly("review");
    assertThat(properties.security().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.services().clientId()).isEqualTo("risk");
    assertThat(properties.relaySlot()).isEqualTo("risk_relay");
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
            "pk_risk_decision",
            "uk_risk_decision_command",
            "pk_decision_input",
            "pk_policy_version",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }
}
