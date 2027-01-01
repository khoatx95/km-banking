package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.onboarding.application.port.in.CustomerStepUseCase;
import com.kbi.onboarding.application.port.in.DueWorkUseCase;
import com.kbi.onboarding.application.port.in.ResultUseCase;
import com.kbi.onboarding.application.port.in.StartUseCase;
import com.kbi.onboarding.bootstrap.ServiceProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** The context, its connections, its properties and the migrated schema. */
class StartupIT extends Stack {
  @Autowired StartUseCase starts;
  @Autowired CustomerStepUseCase steps;
  @Autowired ResultUseCase results;
  @Autowired DueWorkUseCase work;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithEveryUseCaseWired() {
    assertThat(starts).isNotNull();
    assertThat(steps).isNotNull();
    assertThat(results).isNotNull();
    assertThat(work).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("onboarding_app");
    var consumer = listeners.getListenerContainer("results");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(consumer.getAssignedPartitions()).isNotEmpty());
  }

  @Test
  @Tag("START-002")
  void restartOfTheListenersDoesNotStartTheReplay() {
    // A listener that is stopped while it joins its group can take long to leave it, and the
    // group then gives no partitions to the next one for that long.
    var consumer = listeners.getListenerContainer("results");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(consumer.getAssignedPartitions()).isNotEmpty());

    listeners.stop();
    listeners.start();

    assertThat(listeners.getListenerContainer("results").isRunning()).isTrue();
    assertThat(listeners.getListenerContainer("onboarding-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.callers().bff()).containsExactly("bff");
    assertThat(properties.security().keycloak().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.security().step().issuer()).isEqualTo(Issuer.STEP_NAME);
    assertThat(properties.terms().version()).isEqualTo(Settings.TERMS_VERSION);
    assertThat(properties.features().newApplicationsEnabled()).isTrue();
    assertThat(properties.services().clientId()).isEqualTo("onboarding");
    assertThat(properties.relaySlot()).isEqualTo("onboarding_relay");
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
            "pk_application_workflow",
            "uk_application_workflow_open",
            "ix_application_workflow_status",
            "pk_workflow_transition",
            "uk_workflow_command_open",
            "ix_workflow_command_due",
            "pk_workflow_timer",
            "ix_workflow_timer_due",
            "pk_step_request",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }
}
