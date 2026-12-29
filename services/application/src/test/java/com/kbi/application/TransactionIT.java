package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.application.application.port.out.UnitOfWork;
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

  private com.zaxxer.hikari.HikariDataSource pool() {
    return (com.zaxxer.hikari.HikariDataSource) dataSource;
  }

  @Test
  @Tag("CONS-002")
  @Tag("CONS-003")
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-007")
  void withoutItsEventNoChangeIsKept() {
    UUID application = consented();
    owner().sql("revoke insert on outbox_event from application_app").update();
    try {
      var answer = change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "without-event");

      assertThat(answer.status()).isEqualTo(503);
      assertThat(rows("customer_data_version", application)).isZero();
      assertThat(
              owner()
                  .sql(
                      "select count(*) from request_key where application_id = :id and"
                          + " idempotency_key = 'without-event'")
                  .param("id", application)
                  .query(Long.class)
                  .single())
          .isZero();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to application_app").update();
    }

    assertThat(
            change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "without-event")
                .status())
        .isEqualTo(201);
  }

  @Test
  @Tag("ERR-006")
  @Tag("CON-008")
  @Tag("ABUSE-06")
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-002")
  void lockedApplicationTimesOutAsProblemWithinThePoolLimit() throws SQLException {
    UUID application = consented();
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    try (Connection blocker = administrator()) {
      lockApplication(blocker, application);
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        String key = "locked-" + request;
        waiting.add(
            CompletableFuture.supplyAsync(
                () -> change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, key)));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);
      var first = waiting.getFirst().join();
      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body()).doesNotContain("Exception").doesNotContain("application_record");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(20));
      blocker.rollback();
    }

    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "after").status())
        .isEqualTo(201);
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
      statement.executeUpdate(
          "insert into application_record (application_id) values ('" + id + "')");
      assertThat(
              runtime()
                  .sql("select count(*) from application_record where application_id = :id")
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
    UUID application = consented();

    for (String statement :
        List.of(
            // The same purpose and text version twice.
            "insert into consent select gen_random_uuid(), application_id, purpose, text_version,"
                + " recorded_at, created_at, updated_at, created_by, updated_by from consent",
            // A version of an application that does not exist.
            "insert into customer_data_version values (gen_random_uuid(), 1, 'CHIP', 'x', now(),"
                + " now(), now(), 'a', 'a')",
            "insert into consent (consent_id) values (gen_random_uuid())")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    // The service adds and reads; it can neither change nor delete what was consented or entered.
    for (String statement :
        List.of(
            "update consent set text_version = 'x'",
            "delete from consent",
            "update customer_data_version set version_number = 9",
            "delete from customer_data_version")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(rows("consent", application)).isEqualTo(2);
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(
                Containers.POSTGRES.getJdbcUrl(), "application", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }

  private static void lockApplication(Connection blocker, UUID application) throws SQLException {
    try (Statement statement = blocker.createStatement()) {
      statement.execute(
          "select * from application_record where application_id = '"
              + application
              + "' for update");
    }
  }
}
