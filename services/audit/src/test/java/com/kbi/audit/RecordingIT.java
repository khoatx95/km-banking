package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.audit.application.port.in.RecordEventsUseCase;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.Chain;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.Origin;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** Events from Kafka become entries of the chain, exactly once. */
class RecordingIT extends Stack {
  private static final String TOPIC = "screening.audit-recorded.v1";
  private static final String DEAD = "audit.screening-audit-recorded.v1.dlt";

  @Autowired LedgerRepository ledger;
  @Autowired LedgerHistory history;
  @Autowired UnitOfWork unitOfWork;
  @Autowired RecordEventsUseCase record;
  @Autowired KafkaListenerEndpointRegistry listeners;

  @Test
  @Tag("MSG-002")
  @Tag("MSG-004")
  @Tag("MSG-012")
  @Tag("CONTRACT-005")
  @Tag("CONTRACT-006")
  @Tag("DB-001")
  @Tag("OBS-005")
  @Tag("TX-001")
  @Tag("CONS-001")
  void anEventBecomesAnEntryWithItsFieldsAndItsTrace() {
    UUID application = UUID.randomUUID();
    Map<String, Object> event =
        Events.audit("screening", nextSequence(), application, "check-completed");
    event.put("traceparent", "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01");
    // An attribute a newer publisher might add does not break this consumer.
    event.put("newattribute", "ignored");

    Events.publish(TOPIC, event);

    await().atMost(Duration.ofSeconds(30)).until(() -> entries(application) == 1);
    var row =
        runtime()
            .sql(
                "select source_service, actor, outcome, reason_codes, rule_version, trace_id,"
                    + " event_id::text as event from audit_entry where application_id = :id")
            .param("id", application)
            .query()
            .singleRow();
    assertThat(row)
        .containsEntry("source_service", "screening")
        .containsEntry("actor", "screening")
        .containsEntry("outcome", "COMPLETED")
        .containsEntry("reason_codes", "RULE_A")
        .containsEntry("rule_version", "rules-1")
        .containsEntry("trace_id", "0af7651916cd43dd8448eb211c80319c")
        .containsEntry("event", event.get("id"));
    long head = ledger.head().position();
    var inbox =
        runtime()
            .sql("select count(*) from inbox_event where event_id = :id")
            .param("id", UUID.fromString((String) event.get("id")))
            .query(Long.class)
            .single();
    assertThat(inbox).isEqualTo(1);
    assertThat(head).isPositive();
    assertThat(Chain.check(ChainHead.GENESIS, history.after(0, 100_000))).isEmpty();
  }

  @Test
  @Tag("IDEM-002")
  @Tag("MSG-009")
  @Tag("CONS-005")
  @Tag("CONS-008")
  void repeatedDeliveryAddsNothing() {
    UUID application = UUID.randomUUID();
    var event = Events.audit("screening", nextSequence(), application, "check-completed");

    Events.publish(TOPIC, event);
    Events.publish(TOPIC, event);
    recorded(application, "second-step");

    assertThat(actions(application)).containsExactly("check-completed", "second-step");
  }

  @Test
  @Tag("MSG-010")
  void eventsOfOneApplicationKeepTheirOrder() {
    UUID application = UUID.randomUUID();
    List<String> sent = new ArrayList<>();
    for (int step = 0; step < 20; step++) {
      sent.add("step-" + step);
      Events.publish(TOPIC, Events.audit("screening", nextSequence(), application, "step-" + step));
    }

    await().atMost(Duration.ofSeconds(30)).until(() -> entries(application) == 20);
    assertThat(actions(application)).containsExactlyElementsOf(sent);
  }

  @Test
  @Tag("MSG-005")
  @Tag("MSG-007")
  @Tag("MSG-008")
  @Tag("RES-002")
  @Tag("INPUT-10")
  void brokenEventGoesToTheDeadLettersAtOnceAndTheNextOneIsRecorded() {
    UUID application = UUID.randomUUID();
    var broken = Events.audit("screening", nextSequence(), application, "check-completed");
    broken.put("data", Map.of("actor", "a", "action", "x", "outcome", "OK", "name", "Jane Doe"));
    var foreign = Events.audit("risk", nextSequence(), application, "claims-another-writer");

    Events.publish(TOPIC, broken);
    Events.publish(TOPIC, foreign);
    Events.publishText(TOPIC, "{\"@class\":\"java.lang.Runtime\"}");
    recorded(application, "after-the-broken-ones");

    assertThat(actions(application)).containsExactly("after-the-broken-ones");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            assertThat(Topic.values(DEAD))
                .anyMatch(value -> value.contains((String) broken.get("id")))
                .anyMatch(value -> value.contains((String) foreign.get("id")))
                .anyMatch(value -> value.contains("java.lang.Runtime")));
  }

  @Test
  @Tag("MSG-006")
  @Tag("RES-001")
  @Tag("CON-005")
  void transientFailureIsRetriedUntilItSucceeds() throws SQLException {
    UUID application = UUID.randomUUID();
    try (Connection blocker = administrator()) {
      lockHead(blocker);
      Events.publish(TOPIC, Events.audit("screening", nextSequence(), application, "delayed"));
      // Longer than the lock timeout of 5 s, so the first attempt has failed.
      await().pollDelay(Duration.ofSeconds(7)).until(() -> true);
      assertThat(entries(application)).isZero();
      blocker.rollback();
    }

    await().atMost(Duration.ofSeconds(60)).until(() -> entries(application) == 1);
  }

  @Test
  @Tag("MSG-007")
  @Tag("RES-003")
  @Tag("RES-004")
  @Tag("IDEM-006")
  void anEventThatKeepsFailingWaitsInTheDeadLettersUntilItIsReplayed() throws SQLException {
    UUID application = UUID.randomUUID();
    var event = Events.audit("screening", nextSequence(), application, "replayed");
    var ended =
        Events.envelope(
            "onboarding",
            "status-changed",
            1,
            application,
            Map.of("status", "REJECTED", "decisionMade", true));
    Instant published;
    try (Connection blocker = administrator()) {
      lockHead(blocker);
      lockPeriods(blocker);
      published = Instant.now();
      Events.publish(TOPIC, event);
      Events.publish("onboarding.status-changed.v1", ended);
      await()
          .atMost(Duration.ofSeconds(120))
          .pollInterval(Duration.ofSeconds(3))
          .until(
              () -> holds(DEAD, event) && holds("audit.onboarding-status-changed.v1.dlt", ended));
      blocker.rollback();
    }
    // Four attempts of 5 s each, with pauses of 1, 5 and 25 s.
    assertThat(Duration.between(published, Instant.now())).isGreaterThan(Duration.ofSeconds(50));
    assertThat(entries(application)).isZero();
    assertThat(periods(application)).isZero();

    String operator = Settings.ISSUER.token("operator-1", "operator");
    assertThat(api().post("/v1/dead-letter-replays", operator, "").status()).isEqualTo(202);

    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> entries(application) == 1 && periods(application) == 1);
  }

  private static boolean holds(String topic, Map<String, Object> event) {
    return Topic.values(topic).stream().anyMatch(value -> value.contains((String) event.get("id")));
  }

  private int periods(UUID application) {
    return owner()
        .sql("select count(*) from retention_state where application_id = :id")
        .param("id", application)
        .query(Integer.class)
        .single();
  }

  private static void lockPeriods(Connection blocker) throws SQLException {
    try (Statement statement = blocker.createStatement()) {
      statement.execute("lock table retention_state in exclusive mode");
    }
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-003")
  @Tag("CON-007")
  void concurrentWritersKeepOneUnbrokenChain() {
    UUID application = UUID.randomUUID();
    for (int step = 0; step < 30; step++) {
      Events.publish(TOPIC, Events.audit("screening", nextSequence(), application, "event"));
    }
    String auditor = auditor();
    var searches = new ArrayList<CompletableFuture<Integer>>();
    for (int search = 0; search < 30; search++) {
      searches.add(
          CompletableFuture.supplyAsync(() ->
              api()
                  .get("/v1/audit-entries?limit=1&applicationId=" + application, auditor)
                  .status()));
    }

    searches.forEach(search -> assertThat(search.join()).isEqualTo(200));
    await().atMost(Duration.ofSeconds(30)).until(() -> entries(application) == 60);
    assertThat(Chain.check(ChainHead.GENESIS, history.after(0, 100_000))).isEmpty();
    assertThat(ledger.head().position())
        .isEqualTo(runtime().sql("select count(*) from audit_entry").query(Long.class).single());
  }

  @Test
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-007")
  void failedAppendLeavesNoPartBehind() {
    ChainHead before = ledger.head();
    owner().sql("revoke insert on audit_entry from audit_app").update();
    try {
      assertThat(api().get("/v1/audit-entries?limit=1", auditor()).status()).isEqualTo(503);
    } finally {
      owner().sql("grant insert on audit_entry to audit_app").update();
    }

    assertThat(ledger.head()).isEqualTo(before);
    var pool = (com.zaxxer.hikari.HikariDataSource) dataSource;
    assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
    assertThat(api().get("/v1/audit-entries?limit=1", auditor()).status()).isEqualTo(200);
  }

  @Test
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-002")
  @Tag("CON-008")
  @Tag("ERR-006")
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  @Tag("ABUSE-06")
  void lockedHeadTimesOutAsProblemWithinThePoolLimit() throws SQLException {
    var pool = (com.zaxxer.hikari.HikariDataSource) dataSource;
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    String auditor = auditor();
    try (Connection blocker = administrator()) {
      lockHead(blocker);
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        waiting.add(
            CompletableFuture.supplyAsync(() -> api().get("/v1/audit-entries?limit=1", auditor)));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool.getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool.getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);
      var first = waiting.getFirst().join();
      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body())
          .doesNotContain("Exception")
          .doesNotContain("chain_head")
          .doesNotContain("org.");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      // Waiters queue behind each other; each still gives up within its own limit.
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }

    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool.getHikariPoolMXBean().getActiveConnections() == 0);
  }

  @Test
  @Tag("TX-005")
  @Tag("TX-006")
  void anUncommittedChangeIsNotVisible() throws SQLException {
    assertThat(runtime().sql("show transaction_isolation").query(String.class).single())
        .isEqualTo("read committed");
    ChainHead before = ledger.head();
    try (Connection writer = administrator();
        Statement statement = writer.createStatement()) {
      statement.executeUpdate("update chain_head set last_position = last_position + 100");
      assertThat(ledger.head()).isEqualTo(before);
      writer.rollback();
    }
  }

  @Test
  @Tag("MSG-011")
  @Tag("MSG-006")
  void eventsPublishedWhileTheConsumerIsStoppedAreRecordedAfterItsRestart() {
    UUID application = UUID.randomUUID();
    var recorder = listeners.getListenerContainer("audit-recorded");
    recorder.stop();
    try {
      Events.publish(TOPIC, Events.audit("screening", nextSequence(), application, "while-away"));
      await().pollDelay(Duration.ofSeconds(2)).until(() -> true);
      assertThat(entries(application)).isZero();
    } finally {
      recorder.start();
    }

    await().atMost(Duration.ofSeconds(30)).until(() -> entries(application) == 1);
  }

  @Test
  @Tag("CON-006")
  void workersThatClaimTheSameEventRecordItOnce() {
    UUID application = UUID.randomUUID();
    var event =
        new AuditEvent(
            UUID.randomUUID(),
            new Origin("screening", nextSequence()),
            Instant.now(),
            application,
            null,
            new com.kbi.audit.domain.AuditFact(
                "screening", "claimed-once", "COMPLETED", List.of(), null, null));
    var workers = new ArrayList<CompletableFuture<Void>>();
    for (int worker = 0; worker < 8; worker++) {
      workers.add(CompletableFuture.runAsync(() -> record.record(List.of(event))));
    }

    workers.forEach(CompletableFuture::join);

    assertThat(actions(application)).containsExactly("claimed-once");
    assertThat(Chain.check(ChainHead.GENESIS, history.after(0, 100_000))).isEmpty();
  }

  @Test
  @Tag("TX-004")
  void nestedUnitOfWorkJoinsTheOuterOneAndRollsBackWithIt() {
    UUID id = UUID.randomUUID();
    assertThatThrownBy(() ->
            unitOfWork.execute(() -> {
              unitOfWork.execute(() ->
                  runtime()
                      .sql("insert into inbox_event (event_id) values (:id)")
                      .param("id", id)
                      .update());
              throw new IllegalStateException("after the inner unit");
            }))
        .hasMessage("after the inner unit");

    assertThat(
            runtime()
                .sql("select count(*) from inbox_event where event_id = :id")
                .param("id", id)
                .query(Long.class)
                .single())
        .isZero();
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(Containers.POSTGRES.getJdbcUrl(), "audit", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }

  private static void lockHead(Connection blocker) throws SQLException {
    try (Statement statement = blocker.createStatement()) {
      statement.execute("select * from chain_head for update");
    }
  }
}
