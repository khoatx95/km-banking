package com.kbi.provisioning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.application.port.in.ProvisionUseCase;
import com.kbi.provisioning.application.port.out.UnitOfWork;
import com.kbi.provisioning.domain.Command;
import com.kbi.provisioning.domain.Refusal;
import com.kbi.provisioning.domain.RefusedException;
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
  @Autowired ProvisionUseCase provisioning;

  private HikariDataSource pool() {
    return (HikariDataSource) dataSource;
  }

  private Delivery delivery(UUID application) {
    return new Delivery(UUID.randomUUID(), application, nextSequence());
  }

  private void provisionNow(Delivery delivery, Applicant applicant, UUID command) {
    provisioning.provision(
        delivery, new Command(command, applicant.decision(), DIGEST, Instant.now()));
  }

  @Test
  @Tag("CONS-001")
  @Tag("CONS-002")
  @Tag("CONS-003")
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-007")
  void withoutItsEventNoChangeIsKept() {
    Applicant applicant = approved();
    Delivery delivery = delivery(applicant.application());
    UUID command = UUID.randomUUID();
    owner().sql("revoke insert on outbox_event from provisioning_app").update();
    try {
      assertThatThrownBy(() -> provisionNow(delivery, applicant, command))
          .isInstanceOf(RuntimeException.class);
      // The claim is kept, the result is not: the request stays open for the next command.
      assertThat(state(applicant.application())).isEqualTo("OPEN");
      assertThat(audited(applicant.application())).isEmpty();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to provisioning_app").update();
    }
    owner().sql("update provisioning_request set held_until = null").update();

    provisionNow(delivery(applicant.application()), applicant, command);

    assertThat(state(applicant.application())).isEqualTo("COMPLETED");
    assertThat(others().bank("accounts", applicant.application())).hasSize(1);
    assertThat(audited(applicant.application())).containsExactly("account-opening-tried");
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void failureInsideIsAnsweredWithoutItsCause() {
    owner().sql("revoke insert on outbox_event from provisioning_app").update();
    Api.Answer answer;
    try {
      answer = api().post("/v1/dead-letter-replays", operator(), "");
    } finally {
      owner().sql("grant insert on outbox_event to provisioning_app").update();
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
    try (Connection blocker = administrator();
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table outbox_event in access exclusive mode");
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        waiting.add(
            CompletableFuture.supplyAsync(
                () -> api().post("/v1/dead-letter-replays", operator(), "")));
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
              throw new RefusedException(Refusal.WRONG_STATE);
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
  @Tag("CON-001")
  void twoDeliveriesAtOnceOpenOneAccount() {
    Applicant applicant = approved();
    UUID command = UUID.randomUUID();
    Delivery one = delivery(applicant.application());
    Delivery other = delivery(applicant.application());

    // The one that loses the race does nothing or fails, and Kafka would deliver it again.
    var first =
        CompletableFuture.runAsync(() -> provisionNow(one, applicant, command))
            .exceptionally(lost -> null);
    var second =
        CompletableFuture.runAsync(() -> provisionNow(other, applicant, command))
            .exceptionally(lost -> null);
    CompletableFuture.allOf(first, second).join();

    assertThat(state(applicant.application())).isEqualTo("COMPLETED");
    assertThat(others().bank("accounts", applicant.application())).hasSize(1);
    assertThat(tries(applicant.application())).containsExactly("account-created");
  }

  @Test
  @Tag("DB-005")
  @Tag("DB-006")
  @Tag("DB-007")
  @Tag("DB-009")
  void theDatabaseKeepsItsOwnRules() {
    Applicant applicant = approved();
    provision(applicant);
    for (String statement :
        List.of(
            // A second request of the same application.
            "insert into provisioning_request (application_id, command_id, state, tries, attempts,"
                + " published) select application_id, gen_random_uuid(), 'OPEN', 0, 0, 0 from"
                + " provisioning_request limit 1",
            // A second try with the same number.
            "insert into provisioning_attempt (application_id, attempt_number, command_id,"
                + " started_at) select application_id, attempt_number, command_id, now() from"
                + " provisioning_attempt limit 1",
            // A try of a request that does not exist.
            "insert into provisioning_attempt (application_id, attempt_number, command_id,"
                + " started_at) values (gen_random_uuid(), 1, gen_random_uuid(), now())",
            "update provisioning_request set state = 'FORGOTTEN'")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    // The service can delete the records of an application only by the erasure.
    for (String statement :
        List.of(
            "delete from provisioning_request",
            "delete from provisioning_attempt",
            "delete from application_proof",
            "delete from retention_state")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(rows("provisioning_request", applicant.application())).isEqualTo(1);
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url("provisioning"), "provisioning", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
