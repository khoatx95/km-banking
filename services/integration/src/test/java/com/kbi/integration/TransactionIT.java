package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Transactions, locks, concurrency, connections and the rules of the database. */
class TransactionIT extends Stack {
  @Autowired MeterRegistry meters;

  private HikariDataSource pool() {
    return (HikariDataSource) dataSource;
  }

  private long recorded(UUID application) {
    return owner()
        .sql(
            "select count(*) from provider_operation where application_id = :id and outcome is not"
                + " null")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  @Test
  @Tag("CONS-002")
  @Tag("CONS-003")
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-007")
  void withoutItsAuditEntryNoOutcomeIsKept() {
    UUID application = UUID.randomUUID();
    owner().sql("revoke insert on outbox_event from integration_app").update();
    try {
      var answer = call(SEARCH, application, "no-entry-" + application);

      assertThat(answer.status()).as(answer.body()).isEqualTo(503);
      assertThat(rows("provider_operation", application)).isEqualTo(1);
      assertThat(recorded(application)).isZero();
      assertThat(outbox(application)).isEmpty();
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    } finally {
      owner().sql("grant insert on outbox_event to integration_app").update();
    }
  }

  @Test
  @Tag("ERR-004")
  @Tag("ERR-005")
  @Tag("ERR-006")
  @Tag("CON-008")
  @Tag("ABUSE-06")
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-002")
  void lockedDatabaseTimesOutAsProblemWithinThePoolLimit() throws SQLException {
    var waiting = new ArrayList<CompletableFuture<Api.Answer>>();
    try (Connection blocker = administrator()) {
      try (Statement lock = blocker.createStatement()) {
        lock.execute("select * from audit_sequence for update");
      }
      final Instant asked = Instant.now();
      for (int request = 0; request < 14; request++) {
        String reference = "locked-" + UUID.randomUUID();
        waiting.add(CompletableFuture.supplyAsync(() -> call(SIM, UUID.randomUUID(), reference)));
      }
      await()
          .atMost(Duration.ofSeconds(4))
          .untilAsserted(() ->
              assertThat(pool().getHikariPoolMXBean().getThreadsAwaitingConnection()).isPositive());
      assertThat(pool().getHikariPoolMXBean().getTotalConnections()).isLessThanOrEqualTo(10);

      var first = waiting.getFirst().join();

      assertThat(first.status()).isEqualTo(503);
      assertThat(first.header("Content-Type")).startsWith("application/problem+json");
      assertThat(first.body())
          .doesNotContain("Exception")
          .doesNotContain("audit_sequence")
          .doesNotContain("001090000001");
      waiting.forEach(request -> assertThat(request.join().status()).isEqualTo(503));
      assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(25));
      blocker.rollback();
    }

    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> pool().getHikariPoolMXBean().getActiveConnections() == 0);
    assertThat(call(SIM, UUID.randomUUID(), "after-" + UUID.randomUUID()).status()).isEqualTo(200);
  }

  @Test
  @Tag("RESOURCE-003")
  void theConnectionToProviderIsUsedAgainAndThePermitReturned() {
    String first = "reuse-" + UUID.randomUUID();
    String second = "reuse-" + UUID.randomUUID();

    call(SEARCH, UUID.randomUUID(), first);
    call(SEARCH, UUID.randomUUID(), second);

    assertThat(Simulator.requests(second).getFirst().get("connection").asInt())
        .isEqualTo(Simulator.requests(first).getFirst().get("connection").asInt());
    assertThat(
            meters.find("kbi.integration.permits.used").gauges().stream()
                .mapToDouble(gauge -> gauge.value())
                .sum())
        .isZero();
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-002")
  @Tag("CON-003")
  @Tag("CON-007")
  @Tag("IDEM-003")
  void operationAskedForManyTimesAtOnceReachesTheProviderOnce() {
    UUID application = UUID.randomUUID();
    String reference = "at-once-" + application;
    Simulator.fault("core-banking/create-account", 1, Map.of("delayMs", 500));
    var running = new ArrayList<CompletableFuture<Api.Answer>>();

    for (int request = 0; request < 6; request++) {
      running.add(CompletableFuture.supplyAsync(() -> call(ACCOUNT, application, reference)));
    }
    List<Api.Answer> answers = running.stream().map(CompletableFuture::join).toList();

    assertThat(answers).extracting(Api.Answer::status).isSubsetOf(200, 504).contains(200);
    assertThat(Simulator.requests(reference)).hasSize(1);
    assertThat(rows("provider_operation", application)).isEqualTo(1);
    assertThat(recorded(application)).isEqualTo(1);
  }

  @Test
  @Tag("ERR-001")
  @Tag("TX-008")
  void referenceOfAnotherApplicationIsRefusedAndChangesNothing() {
    String reference = "taken-" + UUID.randomUUID();
    UUID other = UUID.randomUUID();
    assertThat(call(ACCOUNT, UUID.randomUUID(), reference).status()).isEqualTo(200);

    var refused = call(ACCOUNT, other, reference);

    assertThat(refused.status()).isEqualTo(409);
    assertThat(Contracts.problems("openapi.yaml", "Problem", refused.json())).isEmpty();
    assertThat(rows("provider_operation", other)).isZero();
    assertThat(outbox(other)).isEmpty();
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
      statement.executeUpdate("insert into retention_state (application_id) values ('" + id + "')");
      assertThat(
              runtime()
                  .sql("select count(*) from retention_state where application_id = :id")
                  .param("id", id)
                  .query(Long.class)
                  .single())
          .isZero();
      writer.rollback();
    }
  }

  @Test
  @Tag("DB-005")
  @Tag("DB-006")
  @Tag("DB-007")
  @Tag("DB-009")
  @Tag("DB-012")
  void theDatabaseKeepsItsOwnRules() {
    UUID application = UUID.randomUUID();
    call(ACCOUNT, application, "rules-" + application);

    for (String statement :
        List.of(
            // The same operation that cannot be repeated, a second time.
            "insert into provider_operation select gen_random_uuid(), application_id,"
                + " operation_name, safe_to_repeat, provider_name, caller, caller_reference,"
                + " outcome, provider_reference, attempts, duration_ms, started_at from"
                + " provider_operation where not safe_to_repeat",
            // A callback of an operation that does not exist.
            "insert into provider_callback (provider_name, callback_id, operation_id, outcome)"
                + " values ('p', 'c', gen_random_uuid(), 'SUCCEEDED')",
            "insert into provider_operation (operation_id) values (gen_random_uuid())")) {
      assertThatThrownBy(() -> owner().sql(statement).update())
          .as(statement)
          .isInstanceOf(DataIntegrityViolationException.class);
    }
    // The service records; it cannot delete what it did.
    for (String statement :
        List.of("delete from provider_operation", "delete from provider_callback")) {
      assertThatThrownBy(() -> runtime().sql(statement).update())
          .as(statement)
          .hasStackTraceContaining("permission denied");
    }
    assertThat(
            owner()
                .sql(
                    "select count(*) from provider_operation where application_id = :id and"
                        + " created_at is not null and updated_at >= created_at")
                .param("id", application)
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  private static Connection administrator() throws SQLException {
    Connection connection =
        new DriverManagerDataSource(url("integration"), "integration", "owner-password")
            .getConnection();
    connection.setAutoCommit(false);
    return connection;
  }
}
