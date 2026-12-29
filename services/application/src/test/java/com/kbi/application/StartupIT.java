package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.application.application.port.in.ConsentUseCase;
import com.kbi.application.application.port.in.CustomerDataUseCase;
import com.kbi.application.application.port.in.EraseExpiredUseCase;
import com.kbi.application.bootstrap.ServiceProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

class StartupIT extends Stack {
  @Autowired ConsentUseCase consents;
  @Autowired CustomerDataUseCase data;
  @Autowired EraseExpiredUseCase erasure;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithEveryUseCaseWired() {
    assertThat(consents).isNotNull();
    assertThat(data).isNotNull();
    assertThat(erasure).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("application_app");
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
    assertThat(listeners.getListenerContainer("application-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.callers().chipWriters()).containsExactly("ekyc");
    assertThat(properties.callers().historyReaders()).containsExactly("onboarding");
    assertThat(properties.security().audience()).isEqualTo("application");
    assertThat(properties.security().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.encryption().activeVersion()).isEqualTo(1);
    assertThat(properties.relaySlot()).isEqualTo("application_relay");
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
            "pk_application_record",
            "pk_consent",
            "uk_consent_purpose",
            "ix_consent_application",
            "pk_customer_data_version",
            "pk_request_key",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }
}
