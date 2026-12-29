package com.kbi.document;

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

/** Commands, results, statuses and lifecycle events take effect exactly once. */
class MessagingIT extends Stack {
  private static final String SIGNING_DEAD = "document.onboarding-signing-requested.v1.dlt";
  private static final String CLOSED_DEAD = "document.provisioning-account-closed.v1.dlt";

  @Autowired KafkaListenerEndpointRegistry listeners;

  private boolean held(UUID application) {
    return owner()
        .sql("select legal_hold from retention_state where application_id = :id")
        .param("id", application)
        .query(Boolean.class)
        .single();
  }

  private static Map<String, Object> command(UUID application) {
    return signing(application, UUID.randomUUID(), TERMS_DIGEST);
  }

  @Test
  @Tag("MSG-002")
  @Tag("MSG-004")
  @Tag("MSG-012")
  @Tag("CONTRACT-006")
  @Tag("TX-001")
  void validCommandsAreProcessedEvenWithAnAttributeAddedLater() {
    UUID application = applicant();
    var event = command(application);
    event.put("newattribute", "ignored");
    assertThat(
            Contracts.problems("asyncapi.yaml", "SigningRequested", Events.JSON.valueToTree(event)))
        .isEmpty();

    publish(SIGNING, event);

    assertThat(rows("signing", application)).isEqualTo(1);
    assertThat(audited(application)).containsExactly("signing-started");
  }

  @Test
  @Tag("MSG-009")
  @Tag("CONS-005")
  @Tag("CONS-008")
  @Tag("IDEM-002")
  void repeatedDeliveryHasOneEffect() {
    UUID application = applicant();
    var event = command(application);

    publish(SIGNING, event);
    Events.publish(SIGNING, event);
    var voided = voiding(application, UUID.randomUUID());
    publish(VOIDING, voided);
    Events.publish(VOIDING, voided);
    var held = hold(application, nextSequence(), "PLACE");
    publish(HOLD_TOPIC, held);
    Events.publish(HOLD_TOPIC, held);
    publish(HOLD_TOPIC, hold(application, nextSequence(), "LIFT"));

    assertThat(events(application, VOIDED)).hasSize(1);
    assertThat(audited(application)).filteredOn("signing-started"::equals).hasSize(1);
    assertThat(audited(application)).filteredOn("legal-hold-applied"::equals).hasSize(2);
    assertThat(held(application)).isFalse();
  }

  @Test
  @Tag("MSG-010")
  void anOlderStatusOrHoldNeverReplacesNewerOne() {
    UUID application = UUID.randomUUID();
    long older = nextSequence();
    long newer = nextSequence();

    publish(HOLD_TOPIC, hold(application, newer, "PLACE"));
    publish(HOLD_TOPIC, hold(application, older, "LIFT"));
    long stale = nextSequence();
    publish(STATUS, statusChanged(application, "CANCELLED", nextSequence()));
    publish(STATUS, statusChanged(application, "DRAFT", stale));

    assertThat(held(application)).isTrue();
    assertThat(
            owner()
                .sql("select closed from application_key where application_id = :id")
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
  void brokenCommandsGoToTheDeadLettersAtOnceAndTheNextOneIsProcessed() {
    UUID application = applicant();
    var broken = command(application);
    broken.put("data", Map.of("commandId", "not-a-command"));
    var foreign = command(application);
    foreign.put("source", "/risk");
    var unversioned = command(application);
    unversioned.put("data", Map.of("commandId", UUID.randomUUID().toString()));

    Events.publish(SIGNING, broken);
    Events.publish(SIGNING, foreign);
    Events.publish(SIGNING, unversioned);
    Events.publishText(SIGNING, "{\"@class\":\"java.lang.Runtime\"}");
    publish(SIGNING, command(application));

    assertThat(rows("signing", application)).isEqualTo(1);
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            assertThat(Topic.values(SIGNING_DEAD))
                .anyMatch(value -> value.contains((String) broken.get("id")))
                .anyMatch(value -> value.contains((String) foreign.get("id")))
                .anyMatch(value -> value.contains((String) unversioned.get("id")))
                .anyMatch(value -> value.contains("java.lang.Runtime")));
  }

  @Test
  @Tag("MSG-006")
  @Tag("RES-001")
  void transientFailureIsRetriedUntilItSucceeds() throws SQLException {
    UUID application = applicant();
    var event = command(application);
    try (Connection blocker = administrator()) {
      lock(blocker, "lock table signing in exclusive mode");
      Events.publish(SIGNING, event);
      // Longer than the lock timeout of 5 s, so the first attempt has failed.
      await().pollDelay(Duration.ofSeconds(7)).until(() -> true);
      assertThat(rows("signing", application)).isZero();
      blocker.rollback();
    }

    processed(event);
    assertThat(rows("signing", application)).isEqualTo(1);
  }

  @Test
  @Tag("MSG-007")
  @Tag("RES-002")
  @Tag("RES-003")
  @Tag("RES-004")
  @Tag("IDEM-006")
  void anEventThatKeepsFailingWaitsInTheDeadLettersUntilItIsReplayed() throws SQLException {
    UUID application = applicant();
    var command = command(application);
    var account = closed(application, "2025-06-01");
    Instant published;
    try (Connection blocker = administrator()) {
      lock(blocker, "lock table signing, retention_state in exclusive mode");
      published = Instant.now();
      Events.publish(SIGNING, command);
      Events.publish(CLOSED_TOPIC, account);
      await()
          .atMost(Duration.ofSeconds(120))
          .pollInterval(Duration.ofSeconds(3))
          .until(() -> holds(SIGNING_DEAD, command) && holds(CLOSED_DEAD, account));
      blocker.rollback();
    }
    // Four attempts of 5 s each, with pauses of 1, 5 and 25 s.
    assertThat(Duration.between(published, Instant.now())).isGreaterThan(Duration.ofSeconds(50));
    assertThat(rows("signing", application)).isZero();

    assertThat(api().post("/v1/dead-letter-replays", operator(), "").status()).isEqualTo(202);

    processed(command);
    processed(account);
    assertThat(rows("signing", application)).isEqualTo(1);
    assertThat(
            owner()
                .sql(
                    "select count(*) from outbox_event where payload like"
                        + " '%dead-letters-replayed%' and payload like '%olive%'")
                .query(Long.class)
                .single())
        .isPositive();
  }

  @Test
  @Tag("MSG-011")
  void commandsPublishedWhileTheConsumerIsStoppedAreProcessedAfterItsRestart() {
    UUID application = applicant();
    var consumer = listeners.getListenerContainer("signing-requested");
    var event = command(application);
    consumer.stop();
    try {
      Events.publish(SIGNING, event);
      await().pollDelay(Duration.ofSeconds(2)).until(() -> true);
      assertThat(rows("signing", application)).isZero();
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
        new DriverManagerDataSource(url("document"), "document", "owner-password").getConnection();
    connection.setAutoCommit(false);
    return connection;
  }

  private static void lock(Connection blocker, String sql) throws SQLException {
    try (Statement statement = blocker.createStatement()) {
      statement.execute(sql);
    }
  }
}
