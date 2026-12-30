package com.kbi.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.review.application.model.Delivery;
import com.kbi.review.application.port.in.CommandUseCase;
import com.kbi.review.application.port.out.UnitOfWork;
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

  private void openNow(Delivery delivery, Applicant applicant, UUID command) {
    commands.openCase(delivery, command, applicant.decision());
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
    owner().sql("revoke insert on outbox_event from review_app").update();
    try {
      assertThatThrownBy(() -> openNow(delivery, applicant, command))
          .isInstanceOf(RuntimeException.class);
      assertThat(rows("review_case", applicant.application())).isZero();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to review_app").update();
    }

    openNow(delivery, applicant, command);

    assertThat(rows("review_case", applicant.application())).isEqualTo(1);
    assertThat(audited(applicant.application())).containsExactly("case-opened");
  }

  @Test
  @Tag("TX-008")
  void refusalAfterTheAnswersArrivedKeepsNothing() {
    Applicant applicant = applicant();
    Delivery delivery = delivery(applicant.application());
    others().failing.put("/v1/decisions/", 503);
    try {
      openNow(delivery, applicant, UUID.randomUUID());
    } finally {
      others().reset();
    }

    assertThat(rows("review_case", applicant.application())).isZero();
    assertThat(events(applicant.application(), DECIDED)).isEmpty();
    assertThat(audited(applicant.application())).isEmpty();
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void failureInsideIsAnsweredWithoutItsCause() {
    String caseId = open(applicant());
    // A stored value that the service does not know.
    String constraint = "ck_review_case_priority";
    owner().sql("alter table review_case drop constraint " + constraint).update();
    String update = "update review_case set priority = :priority where case_id = :id";
    UUID id = UUID.fromString(caseId);
    owner().sql(update).param("priority", "BROKEN").param("id", id).update();
    Api.Answer answer;
    try {
      answer = api().get("/v1/cases/" + caseId, rita());
    } finally {
      owner().sql(update).param("priority", "NORMAL").param("id", id).update();
      owner()
          .sql(
              "alter table review_case add constraint "
                  + constraint
                  + " check (priority in ('HIGH', 'NORMAL'))")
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
    String path = "/v1/cases/" + UUID.randomUUID();
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    try (Connection blocker = administrator();
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table review_case in access exclusive mode");
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        waiting.add(CompletableFuture.supplyAsync(() -> api().get(path, rita())));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);

      var first = waiting.getFirst().join();

      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body()).doesNotContain("Exception").doesNotContain("review_case");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(api().get(path, rita()).status()).isEqualTo(404);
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
  @Tag("CON-001")
  @Tag("API-004")
  void ofTwoReviewersWhoTakeCaseAtOnceOneHoldsIt() {
    String caseId = open(applicant());
    var first = CompletableFuture.supplyAsync(() -> claim(caseId, rita()));
    var second = CompletableFuture.supplyAsync(() -> claim(caseId, minh()));

    assertThat(List.of(first.join().status(), second.join().status()))
        .containsExactlyInAnyOrder(200, 409);
    assertThat(
            owner()
                .sql(
                    "select count(*) from case_assignment where case_id = cast(:id as uuid) and"
                        + " released_at is null")
                .param("id", caseId)
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  @Tag("DB-005")
  @Tag("DB-006")
  @Tag("DB-007")
  @Tag("DB-009")
  void theDatabaseKeepsItsOwnRules() {
    Applicant applicant = applicant();
    String caseId = open(applicant);
    claim(caseId, rita());
    propose(caseId, rita(), "APPROVE", "identity-confirmed");
    claim(caseId, minh());
    for (String statement :
        List.of(
            // A second case of the same command.
            "insert into review_case (case_id, application_id, command_id, priority,"
                + " risk_reasons, status, opened_at, due_at) select gen_random_uuid(),"
                + " application_id, command_id, priority, risk_reasons, status, opened_at, due_at"
                + " from review_case limit 1",
            // A second reviewer on a case that one holds.
            "insert into case_assignment (assignment_id, case_id, reviewer, assigned_at) select"
                + " gen_random_uuid(), case_id, 'hoa', now() from case_assignment where"
                + " released_at is null limit 1",
            // A second proposal that waits.
            "insert into case_proposal (proposal_id, case_id, reason_code, proposer,"
                + " proposed_at) select gen_random_uuid(), case_id, reason_code, 'hoa', now()"
                + " from case_proposal where answered_at is null limit 1",
            // The proposer as the second person.
            "update case_proposal set confirmer = proposer where answered_at is null",
            // An assignment to a case that does not exist.
            "insert into case_assignment (assignment_id, case_id, reviewer, assigned_at) values"
                + " (gen_random_uuid(), gen_random_uuid(), 'hoa', now())",
            "update review_case set status = 'FORGOTTEN'")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    // The service can delete the records of an application only by the erasure.
    for (String statement :
        List.of(
            "delete from review_case",
            "delete from case_assignment",
            "delete from case_proposal",
            "delete from retention_state")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(rows("review_case", applicant.application())).isEqualTo(1);
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url("review"), "review", "owner-password").getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
