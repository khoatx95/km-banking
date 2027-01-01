package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** Sessions and sign-ins in the database: what is written, what is refused and what waits. */
class DatabaseIT extends Stack {
  @Autowired DataSource dataSource;

  @Test
  @Tag("DB-002")
  @Tag("DB-003")
  @Tag("DB-004")
  @Tag("DB-012")
  @Tag("TX-001")
  void sessionIsWrittenReadUpdatedAndRemoved() {
    Browser operator = signedIn("operator");
    final var written = row();
    CLOCK.forward(Duration.ofMinutes(2));
    operator.get("/console");
    final var used = row();
    operator.submit("/console", "/console/sign-out", "");

    assertThat(written)
        .containsEntry("role_names", "operator")
        .containsEntry("subject", "subject-of-operator")
        .containsEntry("created_by", "console")
        .containsEntry("updated_by", "console");
    assertThat(written.get("created_at")).isNotNull();
    assertThat(used.get("last_seen_at")).isNotEqualTo(written.get("last_seen_at"));
    assertThat(sessionRows()).isZero();
  }

  @Test
  @Tag("DB-005")
  @Tag("DB-007")
  @Tag("MIG-005")
  void theDatabaseRefusesSecondAndAnIncompleteRow() {
    signedIn("operator");

    assertThatThrownBy(() ->
            database.sql("insert into staff_session select * from staff_session limit 1").update())
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() ->
            database.sql("insert into sign_in_attempt (state_hash) values ('\\x00')").update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @Tag("CON-002")
  @Tag("CON-003")
  @Tag("CON-007")
  void oneSignInGivesOneSessionHoweverOftenItsAnswerArrives() {
    var started = start();
    String code = KEYCLOAK.authorize(started.query(), login("operator"));

    var answers =
        IntStream.range(0, 4)
            .mapToObj(number -> CompletableFuture.supplyAsync(() -> callback(started, code)))
            .toList()
            .stream()
            .map(CompletableFuture::join)
            .toList();

    assertThat(answers).filteredOn(answer -> answer.statusCode() == 303).hasSize(1);
    assertThat(sessionRows()).isEqualTo(1);
  }

  @Test
  @Tag("CON-005")
  @Tag("CON-008")
  @Tag("ERR-006")
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("RESOURCE-002")
  void rowThatIsHeldElsewhereMakesTheRequestFailInTimeAndChangeNothing() throws SQLException {
    KEYCLOAK.accessSeconds = 5;
    Browser operator = signedIn("operator");
    var before = row();

    try (Connection other = owner();
        Statement statement = other.createStatement()) {
      other.setAutoCommit(false);
      statement.execute("select 1 from staff_session for update");

      var answer = operator.get("/console/applications");

      assertThat(answer.statusCode()).isEqualTo(503);
      other.rollback();
    }
    assertThat(row().get("access_token")).isEqualTo(before.get("access_token"));
  }

  @Test
  @Tag("TX-008")
  @Tag("TX-006")
  void refusedRenewalLeavesNoHalfWrittenTokens() {
    KEYCLOAK.accessSeconds = 5;
    Browser operator = signedIn("operator");
    KEYCLOAK.server.responder = request -> Upstream.Reply.json(500, "{}");

    var answer = operator.get("/console/applications");

    assertThat(answer.statusCode()).isEqualTo(503);
    // The session stays: an unavailable Keycloak ends nothing.
    assertThat(sessionRows()).isEqualTo(1);
  }

  @Test
  @Tag("RESOURCE-001")
  @Tag("DB-009")
  @Tag("JOB-001")
  @Tag("JOB-002")
  @Tag("JOB-004")
  void theJobRemovesWhatHasEndedOnlyAndCanRunAgain() {
    signedIn("operator");
    CLOCK.forward(Duration.ofMinutes(10));
    signedIn("reviewer");
    CLOCK.forward(Duration.ofMinutes(6));

    cleanUp.removeEnded();
    cleanUp.removeEnded();

    assertThat(database.sql("select role_names from staff_session").query(String.class).list())
        .containsExactly("reviewer");
    assertThat(((HikariDataSource) dataSource).getHikariPoolMXBean().getActiveConnections())
        .isZero();
  }

  @Test
  @Tag("MIG-002")
  @Tag("MIG-003")
  @Tag("MIG-004")
  @Tag("MIG-006")
  void migratingAnExistingDatabaseAgainChangesNothing() {
    Browser operator = signedIn("operator");
    Flyway flyway =
        Flyway.configure()
            .dataSource(Containers.POSTGRES.getJdbcUrl(), "console", "owner-password")
            .load();

    var result = flyway.migrate();
    flyway.validate();

    assertThat(result.migrationsExecuted).isZero();
    assertThat(operator.get("/console").statusCode()).isEqualTo(200);
  }

  @org.springframework.beans.factory.annotation.Autowired
  com.kbi.console.application.port.in.CleanUpUseCase cleanUp;

  private Map<String, @Nullable Object> row() {
    return database.sql("select * from staff_session").query().singleRow();
  }

  private static Connection owner() throws SQLException {
    return DriverManager.getConnection(
        Containers.POSTGRES.getJdbcUrl(), "console", "owner-password");
  }
}
