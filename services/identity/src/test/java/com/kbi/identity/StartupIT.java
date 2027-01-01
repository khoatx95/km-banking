package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.identity.application.port.in.CommandUseCase;
import com.kbi.identity.application.port.in.DeviceUseCase;
import com.kbi.identity.application.port.in.PasskeyUseCase;
import com.kbi.identity.application.port.in.PhoneUseCase;
import com.kbi.identity.bootstrap.ServiceProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** The context, its connections, its properties and the migrated schema. */
class StartupIT extends Stack {
  @Autowired PhoneUseCase phones;
  @Autowired DeviceUseCase devices;
  @Autowired PasskeyUseCase passkeys;
  @Autowired CommandUseCase commands;
  @Autowired ServiceProperties properties;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithEveryUseCaseWired() {
    assertThat(phones).isNotNull();
    assertThat(devices).isNotNull();
    assertThat(passkeys).isNotNull();
    assertThat(commands).isNotNull();
  }

  @Test
  @Tag("START-004")
  void connectionsToTheDatabaseAndTheBrokerAreEstablished() {
    assertThat(runtime().sql("select current_user").query(String.class).single())
        .isEqualTo("identity_app");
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
    assertThat(listeners.getListenerContainer("identity-replay").isRunning()).isFalse();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.callers().onboarding()).containsExactly("onboarding");
    assertThat(properties.security().issuer()).isEqualTo(Issuer.NAME);
    assertThat(properties.stepAudiences())
        .containsExactly("onboarding", "document", "notification");
    assertThat(properties.services().clientId()).isEqualTo("identity");
    assertThat(properties.relaySlot()).isEqualTo("identity_relay");
    assertThat(properties.services().toString()).doesNotContain("secret");
    assertThat(properties.keys().toString()).doesNotContain(properties.keys().hash());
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
            "pk_subject",
            "uk_subject_number",
            "ix_phone_verification_number",
            "pk_device_binding",
            "ix_challenge_application",
            "pk_credential",
            "ix_retention_state_due",
            "pk_inbox_event",
            "pk_outbox_event");
    assertThat(runtime().sql("select count(*) from audit_sequence").query(Long.class).single())
        .isEqualTo(1);
  }
}
