package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** The events of other services change the record period and the holds, exactly once. */
class MessagingIT extends Stack {
  private static final String STATUS_DEAD = "integration.onboarding-status-changed.v1.dlt";
  private static final String CLOSED_DEAD = "integration.provisioning-account-closed.v1.dlt";

  @Autowired KafkaListenerEndpointRegistry listeners;

  private Instant endsAt(UUID application) {
    return owner()
        .sql(
            "select coalesce(closed_ends_at, status_ends_at) from retention_state where"
                + " application_id = :id")
        .param("id", application)
        .query(java.time.OffsetDateTime.class)
        .optional()
        .map(java.time.OffsetDateTime::toInstant)
        .orElse(null);
  }

  @Test
  @Tag("MSG-002")
  @Tag("MSG-004")
  @Tag("MSG-012")
  @Tag("CONTRACT-006")
  @Tag("TX-001")
  void validEventsAreProcessedEvenWithAnAttributeAddedLater() {
    UUID application = UUID.randomUUID();
    var event = status(application, nextSequence(), "FAILED", true, "2025-03-01T10:00:00Z");
    event.put("newattribute", "ignored");
    assertThat(Contracts.problems("asyncapi.yaml", "StatusChanged", Events.JSON.valueToTree(event)))
        .isEmpty();

    publish(STATUS_TOPIC, event);

    assertThat(endsAt(application)).isEqualTo(Instant.parse("2030-03-02T10:00:00Z"));
  }

  @Test
  @Tag("IDEM-002")
  @Tag("MSG-009")
  @Tag("CONS-005")
  @Tag("CONS-008")
  void repeatedDeliveryHasOneEffect() {
    UUID application = UUID.randomUUID();
    var held = hold(application, nextSequence(), "PLACE");

    publish(HOLD_TOPIC, held);
    Events.publish(HOLD_TOPIC, held);
    var released = hold(application, nextSequence(), "LIFT");
    publish(HOLD_TOPIC, released);

    assertThat(audited(application))
        .containsExactly("legal-hold-applied COMPLETED", "legal-hold-applied COMPLETED");
    assertThat(
            owner()
                .sql("select legal_hold from retention_state where application_id = :id")
                .param("id", application)
                .query(Boolean.class)
                .single())
        .isFalse();
  }

  @Test
  @Tag("MSG-010")
  void olderStatusOrHoldNeverReplacesNewerOne() {
    UUID application = UUID.randomUUID();
    long older = nextSequence();
    long newer = nextSequence();

    publish(STATUS_TOPIC, status(application, newer, "REJECTED", true, "2025-01-01T00:00:00Z"));
    publish(STATUS_TOPIC, status(application, older, "SUBMITTED", false, "2025-01-02T00:00:00Z"));
    publish(HOLD_TOPIC, hold(application, newer, "PLACE"));
    publish(HOLD_TOPIC, hold(application, older, "LIFT"));

    assertThat(endsAt(application)).isEqualTo(Instant.parse("2030-01-02T00:00:00Z"));
    assertThat(
            owner()
                .sql("select legal_hold from retention_state where application_id = :id")
                .param("id", application)
                .query(Boolean.class)
                .single())
        .isTrue();
  }

  @Test
  @Tag("MSG-005")
  @Tag("MSG-007")
  @Tag("MSG-008")
  @Tag("RES-002")
  @Tag("INPUT-10")
  void brokenEventsGoToTheDeadLettersAtOnceAndTheNextOneIsProcessed() {
    UUID application = UUID.randomUUID();
    var broken = status(application, nextSequence(), "REJECTED", true, null);
    broken.put("data", Map.of("status", "lower case", "decisionMade", true));
    var foreign = status(application, nextSequence(), "REJECTED", true, null);
    foreign.put("source", "/risk");

    Events.publish(STATUS_TOPIC, broken);
    Events.publish(STATUS_TOPIC, foreign);
    Events.publishText(STATUS_TOPIC, "{\"@class\":\"java.lang.Runtime\"}");
    publish(STATUS_TOPIC, status(application, nextSequence(), "FAILED", true, null));

    assertThat(audited(application)).isEmpty();
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            assertThat(Topic.values(STATUS_DEAD))
                .anyMatch(value -> value.contains((String) broken.get("id")))
                .anyMatch(value -> value.contains((String) foreign.get("id")))
                .anyMatch(value -> value.contains("java.lang.Runtime")));
  }

  @Test
  @Tag("MSG-006")
  @Tag("RES-001")
  void transientFailureIsRetriedUntilItSucceeds() throws SQLException {
    UUID application = UUID.randomUUID();
    var event = status(application, nextSequence(), "FAILED", true, null);
    try (Connection blocker = administrator()) {
      lock(blocker, "lock table retention_state in exclusive mode");
      Events.publish(STATUS_TOPIC, event);
      // Longer than the lock timeout of 5 s, so the first attempt has failed.
      await().pollDelay(Duration.ofSeconds(7)).until(() -> true);
      assertThat(endsAt(application)).isNull();
      blocker.rollback();
    }

    processed(event);
    assertThat(endsAt(application)).isNotNull();
  }

  @Test
  @Tag("MSG-007")
  @Tag("RES-003")
  @Tag("RES-004")
  @Tag("IDEM-006")
  void anEventThatKeepsFailingWaitsInTheDeadLettersUntilItIsReplayed() throws SQLException {
    UUID application = UUID.randomUUID();
    var ended = status(application, nextSequence(), "FAILED", true, null);
    var account = closed(application, "2025-06-01");
    Instant published;
    try (Connection blocker = administrator()) {
      lock(blocker, "lock table retention_state in exclusive mode");
      published = Instant.now();
      Events.publish(STATUS_TOPIC, ended);
      Events.publish(CLOSED_TOPIC, account);
      await()
          .atMost(Duration.ofSeconds(120))
          .pollInterval(Duration.ofSeconds(3))
          .until(() -> holds(STATUS_DEAD, ended) && holds(CLOSED_DEAD, account));
      blocker.rollback();
    }
    // Four attempts of 5 s each, with pauses of 1, 5 and 25 s.
    assertThat(Duration.between(published, Instant.now())).isGreaterThan(Duration.ofSeconds(50));
    assertThat(endsAt(application)).isNull();

    String operator = Settings.ISSUER.person("operator-1", "operator");
    assertThat(api().post("/v1/dead-letter-replays", operator, "").status()).isEqualTo(202);

    processed(ended);
    processed(account);
    assertThat(endsAt(application)).isEqualTo(Instant.parse("2030-06-01T17:00:00Z"));
    assertThat(
            owner()
                .sql(
                    "select count(*) from outbox_event where payload like"
                        + " '%dead-letters-replayed%' and payload like '%operator-1%'")
                .query(Long.class)
                .single())
        .isPositive();
  }

  @Test
  @Tag("MSG-011")
  void eventsPublishedWhileTheConsumerIsStoppedAreProcessedAfterItsRestart() {
    UUID application = UUID.randomUUID();
    var consumer = listeners.getListenerContainer("status-changed");
    var event = status(application, nextSequence(), "FAILED", true, null);
    consumer.stop();
    try {
      Events.publish(STATUS_TOPIC, event);
      await().pollDelay(Duration.ofSeconds(2)).until(() -> true);
      assertThat(endsAt(application)).isNull();
    } finally {
      consumer.start();
    }

    processed(event);
  }

  private static boolean holds(String topic, Map<String, Object> event) {
    return Topic.values(topic).stream().anyMatch(value -> value.contains((String) event.get("id")));
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(
                Containers.POSTGRES.getJdbcUrl(), "integration", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }

  private static void lock(Connection blocker, String sql) throws SQLException {
    try (Statement statement = blocker.createStatement()) {
      statement.execute(sql);
    }
  }
}
