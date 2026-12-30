package com.kbi.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.risk.application.model.Delivery;
import com.kbi.risk.application.port.in.CommandUseCase;
import com.kbi.risk.application.port.out.UnitOfWork;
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

  private void decideNow(Delivery delivery, Applicant applicant, UUID command) {
    commands.decide(delivery, command, applicant.ekycCheck(), applicant.screeningCheck());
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
    owner().sql("revoke insert on outbox_event from risk_app").update();
    try {
      assertThatThrownBy(() -> decideNow(delivery, applicant, command))
          .isInstanceOf(RuntimeException.class);
      assertThat(rows("risk_decision", applicant.application())).isZero();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to risk_app").update();
    }

    decideNow(delivery, applicant, command);

    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
    assertThat(audited(applicant.application())).containsExactly("application-decided");
  }

  @Test
  @Tag("TX-008")
  void refusalAfterTheAnswersArrivedKeepsNothing() {
    Applicant applicant = applicant();
    Delivery delivery = delivery(applicant.application());
    others().failing.put("phone-owner-check", 503);
    try {
      decideNow(delivery, applicant, UUID.randomUUID());
    } finally {
      others().reset();
    }

    assertThat(rows("risk_decision", applicant.application())).isZero();
    assertThat(events(applicant.application(), DECIDED)).isEmpty();
    assertThat(audited(applicant.application())).isEmpty();
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void failureInsideIsAnsweredWithoutItsCause() {
    String decisionId = decide(applicant()).get("decisionId").asString();
    // A stored value that the service does not know.
    String constraint = "ck_decision_input_owner";
    owner().sql("alter table decision_input drop constraint " + constraint).update();
    String update = "update decision_input set sim_owner = :owner where decision_id = :id";
    UUID id = UUID.fromString(decisionId);
    owner().sql(update).param("owner", "BROKEN").param("id", id).update();
    Api.Answer answer;
    try {
      answer = api().get("/v1/decisions/" + decisionId, review());
    } finally {
      owner().sql(update).param("owner", "MATCH").param("id", id).update();
      owner()
          .sql(
              "alter table decision_input add constraint "
                  + constraint
                  + " check (sim_owner in ('MATCH', 'MISMATCH', 'UNAVAILABLE'))")
          .update();
    }

    assertThat(answer.status()).isEqualTo(500);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.body())
        .doesNotContain("Exception")
        .doesNotContain("BROKEN")
        .doesNotContain("com.kbi");
  }

  @Test
  @Tag("ERR-006")
  @Tag("CON-008")
  @Tag("ABUSE-06")
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-002")
  void lockedRecordsTimeOutAsProblemsWithinThePoolLimit() throws SQLException {
    String path = "/v1/decisions/" + UUID.randomUUID();
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    try (Connection blocker = administrator();
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table risk_decision in access exclusive mode");
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        waiting.add(CompletableFuture.supplyAsync(() -> api().get(path, review())));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);

      var first = waiting.getFirst().join();

      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body()).doesNotContain("Exception").doesNotContain("risk_decision");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(api().get(path, review()).status()).isEqualTo(404);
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
    decide(applicant);
    for (String statement :
        List.of(
            // A second decision of the same command.
            "insert into risk_decision (decision_id, application_id, command_id, outcome, score,"
                + " reason_codes, decided_at, policy_version) select gen_random_uuid(),"
                + " application_id, command_id, outcome, score, reason_codes, decided_at,"
                + " policy_version from risk_decision limit 1",
            // Inputs of a decision that does not exist.
            "insert into decision_input (decision_id, sim_owner) values (gen_random_uuid(),"
                + " 'MATCH')",
            "update risk_decision set outcome = 'OPEN'")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    // The service can delete the records of an application only by the erasure.
    for (String statement :
        List.of(
            "delete from risk_decision",
            "delete from decision_input",
            "delete from policy_version",
            "delete from retention_state",
            "update risk_decision set outcome = 'APPROVE'")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url("risk"), "risk", "owner-password").getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
