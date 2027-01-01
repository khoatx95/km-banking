package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.screening.application.model.Delivery;
import com.kbi.screening.application.port.in.CommandUseCase;
import com.kbi.screening.application.port.out.UnitOfWork;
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
  @Autowired CommandUseCase commands;

  private HikariDataSource pool() {
    return (HikariDataSource) dataSource;
  }

  private Delivery delivery(UUID application) {
    return new Delivery(UUID.randomUUID(), application, nextSequence());
  }

  @Test
  @Tag("CONS-001")
  @Tag("CONS-002")
  @Tag("CONS-003")
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-007")
  void withoutItsEventNoChangeIsKept() {
    Applicant applicant = applicant();
    Delivery delivery = delivery(applicant.application());
    UUID command = UUID.randomUUID();
    owner().sql("revoke insert on outbox_event from screening_app").update();
    try {
      assertThatThrownBy(() -> commands.screen(delivery, command))
          .isInstanceOf(RuntimeException.class);
      assertThat(rows("screening_check", applicant.application())).isZero();
      assertThat(rows("identity_hash", applicant.application())).isZero();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to screening_app").update();
    }

    commands.screen(delivery, command);

    assertThat(rows("screening_check", applicant.application())).isEqualTo(1);
    assertThat(audited(applicant.application())).containsExactly("applicant-screened");
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void failureInsideIsAnsweredWithoutItsCause() {
    String checkId = screen(applicant().application()).get("checkId").asString();
    owner()
        .sql("update screening_check set list_versions = 'broken' where screening_id = :id")
        .param("id", UUID.fromString(checkId))
        .update();

    var answer = api().get("/v1/checks/" + checkId, risk());

    assertThat(answer.status()).isEqualTo(500);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.body())
        .doesNotContain("Exception")
        .doesNotContain("broken")
        .doesNotContain("com.kbi");
  }

  @Test
  @Tag("ERR-006")
  @Tag("CON-008")
  @Tag("ABUSE-06")
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-002")
  void lockedRecordsTimeOutAsProblemsWithinThePoolLimit() throws SQLException {
    String path = "/v1/checks/" + UUID.randomUUID();
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    try (Connection blocker = administrator();
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table screening_check in access exclusive mode");
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        waiting.add(CompletableFuture.supplyAsync(() -> api().get(path, risk())));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);

      var first = waiting.getFirst().join();

      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body()).doesNotContain("Exception").doesNotContain("screening_check");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(api().get(path, risk()).status()).isEqualTo(404);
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
    Applicant applicant = applicant();
    screen(applicant.application());
    for (String statement :
        List.of(
            // A second check of the same command.
            "insert into screening_check select gen_random_uuid(), application_id, command_id,"
                + " outcome, screened_at, policy_version, list_versions from screening_check limit"
                + " 1",
            // A match of a check that does not exist.
            "insert into possible_match (screening_id, match_number, match_source, list_name,"
                + " list_version, score, topic) values (gen_random_uuid(), 1, 'WATCHLIST', 'l',"
                + " '1', 1, 't')",
            "update screening_check set outcome = 'OPEN'",
            "insert into blocklist_import (import_id, proposed_by, approved_by) values"
                + " (gen_random_uuid(), 'alice', 'alice')")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    // The service can delete the records of an application only by the erasure.
    for (String statement :
        List.of(
            "delete from screening_check",
            "delete from possible_match",
            "delete from identity_hash",
            "delete from blocklist_entry",
            "delete from policy_version",
            "delete from retention_state",
            "update screening_check set outcome = 'CLEAR'")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(rows("screening_check", applicant.application())).isEqualTo(1);
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url("screening"), "screening", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
