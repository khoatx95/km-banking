package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.document.application.model.Delivery;
import com.kbi.document.application.port.in.SigningUseCase;
import com.kbi.document.application.port.out.UnitOfWork;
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
  @Autowired SigningUseCase signings;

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
    UUID application = applicant();
    Delivery delivery = delivery(application);
    UUID command = UUID.randomUUID();
    owner().sql("revoke insert on outbox_event from document_app").update();
    try {
      assertThatThrownBy(() -> signings.voidRequested(delivery, command))
          .isInstanceOf(RuntimeException.class);
      assertThat(
              owner()
                  .sql("select count(*) from inbox_event where event_id = :id")
                  .param("id", delivery.eventId())
                  .query(Long.class)
                  .single())
          .isZero();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to document_app").update();
    }

    signings.voidRequested(delivery, command);

    assertThat(events(application, VOIDED)).hasSize(1);
    assertThat(audited(application)).containsExactly("terms-voided");
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void failureInsideIsAnsweredWithoutItsCause() {
    UUID application = applicant();
    UUID file = stored(application, "SELFIE", jpeg());
    owner()
        .sql("update stored_file set media_type = 'broken' where file_id = :id")
        .param("id", file)
        .update();

    var answer = api().get("/v1/applications/" + application + "/files", ekyc());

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
    String path = "/v1/applications/" + UUID.randomUUID() + "/files";
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    try (Connection blocker = administrator();
        Statement statement = blocker.createStatement()) {
      statement.execute("lock table stored_file in access exclusive mode");
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        waiting.add(CompletableFuture.supplyAsync(() -> api().get(path, ekyc())));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);

      var first = waiting.getFirst().join();

      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body()).doesNotContain("Exception").doesNotContain("stored_file");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(api().get(path, ekyc()).status()).isEqualTo(200);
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
    UUID application = applicant();
    final UUID file = stored(application, "SELFIE", jpeg());
    UUID command = UUID.randomUUID();
    started(application, command);
    for (String statement :
        List.of(
            // A file longer than 10 MB.
            "update stored_file set size_bytes = 10485761",
            // A grant for a file that does not exist.
            "insert into read_grant (grant_hash, application_id, file_id, reader, purpose,"
                + " expires_at) values ('h', gen_random_uuid(), gen_random_uuid(), 'ekyc', 'p',"
                + " now())",
            "update signing set signing_state = 'OPEN'",
            // Two signings started by one operation of integration.
            "insert into signing (application_id, command_id, terms_version, terms_digest,"
                + " signing_state, operation_id) select application_id, gen_random_uuid(),"
                + " terms_version, terms_digest, signing_state, operation_id from signing limit"
                + " 1")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    // The service can delete the records of an application only by the erasure.
    for (String statement :
        List.of(
            "delete from stored_file",
            "delete from application_key",
            "delete from read_grant",
            "delete from signing",
            "delete from policy_version",
            "delete from retention_state",
            "update policy_version set approver = 'someone'")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(rows("stored_file", application)).isEqualTo(1);
    assertThat(file).isNotNull();
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url("document"), "document", "owner-password").getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
