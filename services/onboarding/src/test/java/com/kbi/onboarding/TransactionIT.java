package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.onboarding.application.port.out.UnitOfWork;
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
  @Tag("CONS-002")
  @Tag("CONS-003")
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-007")
  void withoutItsEventNoChangeIsKept() {
    UUID application = ready();
    owner().sql("revoke insert on outbox_event from onboarding_app").update();
    try {
      var answer = step(application, "submissions", "without-event", "");

      assertThat(answer.status()).isEqualTo(503);
      assertThat(status(application)).isEqualTo("DRAFT");
      assertThat(rows("workflow_command", application)).isZero();
      assertThat(rows("workflow_transition", application)).isZero();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to onboarding_app").update();
    }

    assertThat(step(application, "submissions", "without-event", "").status()).isEqualTo(200);
    assertThat(status(application)).isEqualTo("EKYC_PENDING");
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void failureInsideIsAnsweredWithoutItsCause() {
    UUID application = draft();
    owner()
        .sql(
            "update application_workflow set status = 'DRAFT', workflow_version = 99 where"
                + " application_id = :id")
        .param("id", application)
        .update();

    var answer = step(application, "cancellations", "unknown-version", "");

    assertThat(answer.status()).isEqualTo(500);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.body())
        .doesNotContain("Exception")
        .doesNotContain("transition table")
        .doesNotContain("com.kbi");
  }

  @Test
  @Tag("ERR-006")
  @Tag("CON-008")
  @Tag("ABUSE-06")
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-002")
  void lockedApplicationTimesOutAsProblemWithinThePoolLimit() throws SQLException {
    UUID application = draft();
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    try (Connection blocker = administrator()) {
      lockApplication(blocker, application);
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        String key = "locked-" + request;
        waiting.add(
            CompletableFuture.supplyAsync(() -> step(application, "cancellations", key, "")));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);
      var first = waiting.getFirst().join();
      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body()).doesNotContain("Exception").doesNotContain("application_workflow");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }

    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(step(application, "cancellations", "after", "").status()).isEqualTo(200);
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
  @Tag("DB-005")
  @Tag("DB-006")
  @Tag("DB-007")
  @Tag("DB-009")
  void theDatabaseKeepsItsOwnRules() {
    UUID application = submitted();

    for (String statement :
        List.of(
            // A second open application of the same phone number.
            "insert into application_workflow select gen_random_uuid(), subject_id,"
                + " device_thumbprint, workflow_version, status, status_since, status_sequence,"
                + " reason_code, consents, passkey_registered, ekyc_check_id, screening_check_id,"
                + " screened_at, phone_owner, decision_id, decision_made, signed_terms_digest,"
                + " row_version, created_at, updated_at, created_by, updated_by from"
                + " application_workflow where application_id = '"
                + application
                + "'",
            // A command of an application that does not exist.
            "insert into workflow_command (command_id, application_id, step, sent_count,"
                + " opened_at) values (gen_random_uuid(), gen_random_uuid(), 'EKYC', 1, now())",
            "insert into application_workflow (application_id) values (gen_random_uuid())")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    // The service adds to the history and can neither change nor delete it.
    for (String statement :
        List.of(
            "update workflow_transition set event_code = 'x'",
            "delete from workflow_transition",
            "delete from application_workflow",
            "delete from step_request")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(rows("workflow_transition", application)).isEqualTo(1);
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(
                Containers.POSTGRES.getJdbcUrl(), "onboarding", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }

  private static void lockApplication(Connection blocker, UUID application) throws SQLException {
    try (Statement statement = blocker.createStatement()) {
      statement.execute(
          "select * from application_workflow where application_id = '"
              + application
              + "' for update");
    }
  }
}
