package com.kbi.risk;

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

/** Commands, statuses and lifecycle events take effect exactly once. */
class MessagingIT extends Stack {
  private static final String DECISION_DEAD = "risk.onboarding-decision-requested.v1.dlt";
  private static final String CLOSED_DEAD = "risk.provisioning-account-closed.v1.dlt";

  @Autowired KafkaListenerEndpointRegistry listeners;

  private boolean held(UUID application) {
    return owner()
        .sql("select legal_hold from retention_state where application_id = :id")
        .param("id", application)
        .query(Boolean.class)
        .single();
  }

  private static Map<String, Object> command(Applicant applicant) {
    return request(applicant, UUID.randomUUID());
  }

  @Test
  @Tag("MSG-002")
  @Tag("MSG-004")
  @Tag("MSG-012")
  @Tag("CONTRACT-006")
  @Tag("TX-001")
  void validCommandsAreProcessedEvenWithAnAttributeAddedLater() {
    Applicant applicant = applicant();
    var event = command(applicant);
    event.put("newattribute", "ignored");
    assertThat(
            Contracts.problems(
                "asyncapi.yaml", "DecisionRequested", Events.JSON.valueToTree(event)))
        .isEmpty();

    publish(REQUESTED, event);

    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
    assertThat(audited(applicant.application())).containsExactly("application-decided");
  }

  @Test
  @Tag("MSG-009")
  @Tag("CONS-005")
  @Tag("CONS-008")
  @Tag("IDEM-002")
  void repeatedDeliveryHasOneEffect() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    var event = command(applicant);

    publish(REQUESTED, event);
    Events.publish(REQUESTED, event);
    var held = hold(application, nextSequence(), "PLACE");
    publish(HOLD_TOPIC, held);
    Events.publish(HOLD_TOPIC, held);
    publish(HOLD_TOPIC, hold(application, nextSequence(), "LIFT"));

    assertThat(events(application, DECIDED)).hasSize(1);
    assertThat(audited(application)).filteredOn("application-decided"::equals).hasSize(1);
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
                .sql(
                    "select status_ends_at is not null from retention_state where application_id"
                        + " = :id")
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
    Applicant applicant = applicant();
    var broken = command(applicant);
    broken.put("data", Map.of("commandId", "not-a-command"));
    var foreign = command(applicant);
    foreign.put("source", "/risk");

    Events.publish(REQUESTED, broken);
    Events.publish(REQUESTED, foreign);
    Events.publishText(REQUESTED, "{\"@class\":\"java.lang.Runtime\"}");
    publish(REQUESTED, command(applicant));

    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            assertThat(Topic.values(DECISION_DEAD))
                .anyMatch(value -> value.contains((String) broken.get("id")))
                .anyMatch(value -> value.contains((String) foreign.get("id")))
                .anyMatch(value -> value.contains("java.lang.Runtime")));
  }

  @Test
  @Tag("MSG-006")
  @Tag("RES-001")
  void transientFailureIsRetriedUntilItSucceeds() throws SQLException {
    Applicant applicant = applicant();
    var event = command(applicant);
    try (Connection blocker = administrator()) {
      lock(blocker, "lock table risk_decision in exclusive mode");
      Events.publish(REQUESTED, event);
      // Longer than the lock timeout of 5 s, so the first attempt has failed.
      await().pollDelay(Duration.ofSeconds(7)).until(() -> true);
      assertThat(rows("risk_decision", applicant.application())).isZero();
      blocker.rollback();
    }

    processed(event);
    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
  }

  @Test
  @Tag("MSG-007")
  @Tag("RES-002")
  @Tag("RES-003")
  @Tag("RES-004")
  @Tag("IDEM-006")
  @Tag("AUDIT-04")
  void anEventThatKeepsFailingWaitsInTheDeadLettersUntilItIsReplayed() throws SQLException {
    Applicant applicant = applicant();
    var command = command(applicant);
    var account = closed(applicant.application(), "2025-06-01");
    Instant published;
    try (Connection blocker = administrator()) {
      lock(blocker, "lock table risk_decision, retention_state in exclusive mode");
      published = Instant.now();
      Events.publish(REQUESTED, command);
      Events.publish(CLOSED_TOPIC, account);
      await()
          .atMost(Duration.ofSeconds(120))
          .pollInterval(Duration.ofSeconds(3))
          .until(() -> holds(DECISION_DEAD, command) && holds(CLOSED_DEAD, account));
      blocker.rollback();
    }
    // Four attempts of 5 s each, with pauses of 1, 5 and 25 s.
    assertThat(Duration.between(published, Instant.now())).isGreaterThan(Duration.ofSeconds(50));
    assertThat(rows("risk_decision", applicant.application())).isZero();

    assertThat(api().post("/v1/dead-letter-replays", operator(), "").status()).isEqualTo(202);

    processed(command);
    processed(account);
    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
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
    Applicant applicant = applicant();
    var consumer = listeners.getListenerContainer("decision-requested");
    var event = command(applicant);
    consumer.stop();
    try {
      Events.publish(REQUESTED, event);
      await().pollDelay(Duration.ofSeconds(2)).until(() -> true);
      assertThat(rows("risk_decision", applicant.application())).isZero();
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
        new DriverManagerDataSource(url("risk"), "risk", "owner-password").getConnection();
    connection.setAutoCommit(false);
    return connection;
  }

  private static void lock(Connection blocker, String sql) throws SQLException {
    try (Statement statement = blocker.createStatement()) {
      statement.execute(sql);
    }
  }
}
