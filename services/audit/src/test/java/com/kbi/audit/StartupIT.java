package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.audit.application.port.in.LegalHoldUseCase;
import com.kbi.audit.application.port.in.RecordEventsUseCase;
import com.kbi.audit.application.port.in.SearchEntriesUseCase;
import com.kbi.audit.application.port.in.VerifyChainUseCase;
import com.kbi.audit.bootstrap.AuditProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

class StartupIT extends Stack {
  @Autowired RecordEventsUseCase record;
  @Autowired SearchEntriesUseCase search;
  @Autowired LegalHoldUseCase holds;
  @Autowired VerifyChainUseCase verification;
  @Autowired AuditProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void contextStartsWithEveryUseCaseWired() {
    assertThat(record).isNotNull();
    assertThat(search).isNotNull();
    assertThat(holds).isNotNull();
    assertThat(verification).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("audit_app");
    var recorder = listeners.getListenerContainer("audit-recorded");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(recorder.getAssignedPartitions()).isNotEmpty());
  }

  @Test
  @Tag("START-002")
  void restartOfTheListenersDoesNotStartTheReplay() {
    listeners.stop();
    listeners.start();

    assertThat(listeners.getListenerContainer("audit-recorded").isRunning()).isTrue();
    assertThat(listeners.getListenerContainer("audit-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.sources()).containsExactlyElementsOf(Containers.SERVICES);
    assertThat(properties.keyService().keyName()).isEqualTo("audit-signing");
    assertThat(properties.keyService().readTimeout()).isEqualTo(Duration.ofSeconds(5));
    assertThat(properties.features().searchEnabled()).isTrue();
    assertThat(properties.holdServices()).containsExactly("application", "document");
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
            "pk_audit_entry",
            "ix_audit_entry_application",
            "ix_audit_entry_actor",
            "ix_audit_entry_action",
            "uk_legal_hold_request_waiting",
            "pk_inbox_event");
    assertThat(runtime().sql("select count(*) from chain_head").query(Long.class).single())
        .isEqualTo(1);
  }
}
