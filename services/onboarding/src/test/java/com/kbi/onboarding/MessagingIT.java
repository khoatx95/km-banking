package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** Results and lifecycle events change applications exactly once. */
class MessagingIT extends Stack {
  private static final String EKYC = "ekyc.check-completed.v1";
  private static final String EKYC_DEAD = "onboarding.ekyc-check-completed.v1.dlt";
  private static final String CLOSED_DEAD = "onboarding.provisioning-account-closed.v1.dlt";

  @Autowired KafkaListenerEndpointRegistry listeners;

  private Map<String, Object> passed(UUID application) {
    return result(
        EKYC,
        application,
        command(application, "EKYC"),
        Map.of("outcome", "PASSED", "checkId", UUID.randomUUID().toString()));
  }

  private boolean held(UUID application) {
    return owner()
        .sql("select legal_hold from retention_state where application_id = :id")
        .param("id", application)
        .query(Boolean.class)
        .single();
  }

  @Test
  @Tag("MSG-002")
  @Tag("MSG-004")
  @Tag("MSG-012")
  @Tag("CONTRACT-006")
  @Tag("TX-001")
  void validResultsAreProcessedEvenWithAnAttributeAddedLater() {
    UUID application = submitted();
    var event = passed(application);
    event.put("newattribute", "ignored");
    assertThat(
            Contracts.problems(
                "asyncapi.yaml", "EkycCheckCompleted", Events.JSON.valueToTree(event)))
        .isEmpty();

    publish(EKYC, event);

    assertThat(status(application)).isEqualTo("SCREENING_PENDING");
    assertThat(audited(application)).contains("status-changed", "result-recorded");
  }

  @Test
  @Tag("IDEM-002")
  @Tag("MSG-009")
  @Tag("CONS-005")
  @Tag("CONS-008")
  void repeatedDeliveryHasOneEffect() {
    UUID application = submitted();
    var event = passed(application);

    publish(EKYC, event);
    Events.publish(EKYC, event);
    var held = hold(application, nextSequence(), "PLACE");
    publish(HOLD_TOPIC, held);
    Events.publish(HOLD_TOPIC, held);
    publish(HOLD_TOPIC, hold(application, nextSequence(), "LIFT"));

    assertThat(audited(application)).filteredOn("result-recorded"::equals).hasSize(1);
    assertThat(audited(application)).filteredOn("legal-hold-applied"::equals).hasSize(2);
    assertThat(audited(application)).doesNotContain("event-ignored");
    assertThat(held(application)).isFalse();
  }

  @Test
  @Tag("MSG-010")
  void anOlderHoldNeverReplacesNewerOne() {
    UUID application = draft();
    long older = nextSequence();
    long newer = nextSequence();

    publish(HOLD_TOPIC, hold(application, newer, "PLACE"));
    publish(HOLD_TOPIC, hold(application, older, "LIFT"));

    assertThat(held(application)).isTrue();
  }

  @Test
  @Tag("MSG-005")
  @Tag("MSG-007")
  @Tag("MSG-008")
  @Tag("RES-002")
  @Tag("INPUT-10")
  void brokenResultsGoToTheDeadLettersAtOnceAndTheNextOneIsProcessed() {
    UUID application = submitted();
    var broken = passed(application);
    broken.put("data", Map.of("commandId", "not-a-command", "outcome", "PASSED"));
    var foreign = passed(application);
    foreign.put("source", "/risk");

    Events.publish(EKYC, broken);
    Events.publish(EKYC, foreign);
    Events.publishText(EKYC, "{\"@class\":\"java.lang.Runtime\"}");
    publish(EKYC, passed(application));

    assertThat(status(application)).isEqualTo("SCREENING_PENDING");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            assertThat(Topic.values(EKYC_DEAD))
                .anyMatch(value -> value.contains((String) broken.get("id")))
                .anyMatch(value -> value.contains((String) foreign.get("id")))
                .anyMatch(value -> value.contains("java.lang.Runtime")));
  }

  @Test
  @Tag("MSG-006")
  @Tag("RES-001")
  @Tag("CON-005")
  void transientFailureIsRetriedUntilItSucceeds() throws SQLException {
    UUID application = submitted();
    var event = passed(application);
    try (Connection blocker = administrator()) {
      lock(blocker, "select * from application_workflow for update");
      Events.publish(EKYC, event);
      // Longer than the lock timeout of 5 s, so the first attempt has failed.
      await().pollDelay(Duration.ofSeconds(7)).until(() -> true);
      assertThat(status(application)).isEqualTo("EKYC_PENDING");
      blocker.rollback();
    }

    processed(event);
    assertThat(status(application)).isEqualTo("SCREENING_PENDING");
  }

  @Test
  @Tag("MSG-007")
  @Tag("RES-003")
  @Tag("RES-004")
  @Tag("IDEM-006")
  void anEventThatKeepsFailingWaitsInTheDeadLettersUntilItIsReplayed() throws SQLException {
    UUID application = submitted();
    var result = passed(application);
    var account = closed(application, "2025-06-01");
    Instant published;
    try (Connection blocker = administrator()) {
      lock(blocker, "lock table application_workflow, retention_state in exclusive mode");
      published = Instant.now();
      Events.publish(EKYC, result);
      Events.publish(CLOSED_TOPIC, account);
      await()
          .atMost(Duration.ofSeconds(120))
          .pollInterval(Duration.ofSeconds(3))
          .until(() -> holds(EKYC_DEAD, result) && holds(CLOSED_DEAD, account));
      blocker.rollback();
    }
    // Four attempts of 5 s each, with pauses of 1, 5 and 25 s.
    assertThat(Duration.between(published, Instant.now())).isGreaterThan(Duration.ofSeconds(50));
    assertThat(status(application)).isEqualTo("EKYC_PENDING");

    assertThat(api().post("/v1/dead-letter-replays", operator(), "").status()).isEqualTo(202);

    processed(result);
    processed(account);
    assertThat(status(application)).isEqualTo("SCREENING_PENDING");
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
  void resultsPublishedWhileTheConsumerIsStoppedAreProcessedAfterItsRestart() {
    UUID application = submitted();
    var consumer = listeners.getListenerContainer("results");
    var event = passed(application);
    consumer.stop();
    try {
      Events.publish(EKYC, event);
      await().pollDelay(Duration.ofSeconds(2)).until(() -> true);
      assertThat(status(application)).isEqualTo("EKYC_PENDING");
    } finally {
      consumer.start();
    }

    processed(event);
  }

  @Test
  void resultsOfUnknownApplicationsChangeNothing() {
    UUID application = UUID.randomUUID();

    publish(
        EKYC,
        result(
            EKYC,
            application,
            UUID.randomUUID(),
            Map.of("outcome", "PASSED", "checkId", UUID.randomUUID().toString())));

    assertThat(audited(application)).isEqualTo(List.of());
  }

  private static boolean holds(String topic, Map<String, Object> event) {
    return Topic.values(topic).stream().anyMatch(value -> value.contains((String) event.get("id")));
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(
                Containers.POSTGRES.getJdbcUrl(), "onboarding", "owner-password")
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
