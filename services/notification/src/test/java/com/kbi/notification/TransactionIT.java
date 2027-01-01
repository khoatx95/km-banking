package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.domain.Refusal;
import com.kbi.notification.domain.RefusedException;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Transactions, locks, the connection pool and the constraints of the database. */
class TransactionIT extends Stack {
  @Autowired UnitOfWork unitOfWork;

  private HikariDataSource pool() {
    return (HikariDataSource) dataSource;
  }

  @Test
  @Tag("CONS-001")
  @Tag("CONS-002")
  @Tag("CONS-003")
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-007")
  void withoutItsEventNoResultIsKept() {
    Applicant applicant = applicant();
    changes(applicant.application(), "COMPLETED");
    owner().sql("revoke insert on outbox_event from notification_app").update();
    try {
      assertThatThrownBy(dispatcher::dispatchDue).isInstanceOf(RuntimeException.class);
      // The claim is kept, the result is not: the try stays due when its hold ends.
      assertThat(tries(applicant.application(), "EMAIL")).containsExactly("DUE");
      assertThat(audited(applicant.application())).isEmpty();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to notification_app").update();
    }

    dispatchToTheEnd(applicant.application());

    assertThat(tries(applicant.application(), "EMAIL")).containsExactly("SENT");
    // The provider was asked again with the same reference, which integration answers from its
    // record.
    var sent = others().sent(EMAIL, applicant.application());
    assertThat(sent).hasSizeGreaterThanOrEqualTo(1);
    assertThat(sent)
        .allMatch(call -> call.body().contains(message(applicant.application()).toString()));
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void failureInsideIsAnsweredWithoutItsCause() {
    owner().sql("revoke insert on outbox_event from notification_app").update();
    Api.Answer answer;
    try {
      answer = api().post("/v1/dead-letter-replays", operator(), "");
    } finally {
      owner().sql("grant insert on outbox_event to notification_app").update();
    }

    assertThat(answer.status()).isEqualTo(503);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.body()).doesNotContain("Exception").doesNotContain("com.kbi");
  }

  @Test
  @Tag("ERR-006")
  @Tag("CON-008")
  @Tag("ABUSE-06")
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-002")
  void lockedRecordsTimeOutAsProblemsWithinThePoolLimit() throws SQLException {
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    // Every request has its own thread, so that all wait at once. The common pool decides for
    // itself how many run together, and the later ones then wait after the earlier ones.
    try (Connection blocker = administrator();
        Statement statement = blocker.createStatement();
        ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
      statement.execute("lock table outbox_event in access exclusive mode");
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        waiting.add(
            CompletableFuture.supplyAsync(
                () -> api().post("/v1/dead-letter-replays", operator(), ""), clients));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);

      var first = waiting.getFirst().join();

      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body()).doesNotContain("Exception").doesNotContain("outbox_event");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(api().post("/v1/dead-letter-replays", operator(), "").status()).isEqualTo(202);
  }

  @Test
  @Tag("TX-005")
  @Tag("TX-006")
  void anUncommittedChangeIsNotVisible() throws SQLException {
    UUID id = UUID.randomUUID();
    assertThat(runtime().sql("show transaction_isolation").query(String.class).single())
        .isEqualTo("read committed");
    try (Connection writer = administrator();
        Statement statement = writer.createStatement()) {
      statement.executeUpdate("insert into inbox_event (event_id) values ('" + id + "')");

      assertThat(
              runtime()
                  .sql("select count(*) from inbox_event where event_id = :id")
                  .param("id", id)
                  .query(Long.class)
                  .single())
          .isZero();
      writer.rollback();
    }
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

  @Test
  @Tag("TX-008")
  void businessRefusalInsideUnitOfWorkKeepsNothing() {
    UUID id = UUID.randomUUID();

    assertThatThrownBy(() ->
            unitOfWork.execute(() -> {
              runtime()
                  .sql("insert into inbox_event (event_id) values (:id)")
                  .param("id", id)
                  .update();
              throw new RefusedException(Refusal.UNKNOWN);
            }))
        .isInstanceOf(RefusedException.class);

    assertThat(
            runtime()
                .sql("select count(*) from inbox_event where event_id = :id")
                .param("id", id)
                .query(Long.class)
                .single())
        .isZero();
  }

  @Test
  @Tag("DB-005")
  @Tag("DB-006")
  @Tag("DB-007")
  @Tag("DB-009")
  void theDatabaseKeepsItsOwnRules() {
    changes(applicant().application(), "COMPLETED");
    for (String statement :
        List.of(
            // A second status of the same application.
            "insert into application_status (application_id, status, status_sequence) select"
                + " application_id, status, status_sequence from application_status limit 1",
            // A second try with the same number.
            "insert into delivery_attempt (message_id, channel, attempt_number, state, due_at)"
                + " select message_id, channel, attempt_number, state, due_at from"
                + " delivery_attempt limit 1",
            // A try of a message that does not exist.
            "insert into delivery_attempt (message_id, channel, attempt_number, state, due_at)"
                + " values (gen_random_uuid(), 'SMS', 1, 'DUE', now())",
            "update delivery_attempt set channel = 'FAX'")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url("notification"), "notification", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
