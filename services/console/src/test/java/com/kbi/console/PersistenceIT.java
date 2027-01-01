package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

/** What a copy of the database gives, and what the service's own account can do. */
class PersistenceIT extends Stack {
  @Test
  @Tag("AUTHN-005")
  void theDatabaseHoldsNeitherTheCookieNorToken() {
    String cookie = signedIn("reviewer").cookie().split("=", 2)[1];

    var row =
        database
            .sql("select id_hash, access_token, refresh_token from staff_session")
            .query()
            .singleRow();

    assertThat((byte[]) Objects.requireNonNull(row.get("id_hash"))).hasSize(32);
    assertThat(text(Objects.requireNonNull(row.get("id_hash")))).doesNotContain(cookie);
    // A JWT starts with these letters; the stored value is encrypted.
    assertThat(text(Objects.requireNonNull(row.get("access_token")))).doesNotContain("eyJ");
    assertThat(text(Objects.requireNonNull(row.get("refresh_token")))).doesNotContain("refresh-");
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("CONFIG-05")
  void tokenCopiedToAnotherSessionCannotBeRead() {
    Browser first = signedIn("operator");
    Browser second = signedIn("reviewer");
    database
        .sql(
            "update staff_session set refresh_token = "
                + "(select refresh_token from staff_session where role_names = 'reviewer') "
                + "where role_names = 'operator'")
        .update();

    var answer = first.get("/console/applications");

    assertThat(answer.statusCode()).isEqualTo(500);
    assertThat(answer.body()).contains("Something went wrong").doesNotContain("Exception");
    assertThat(second.get("/console").statusCode()).isEqualTo(200);
  }

  @Test
  @Tag("DB-001")
  void theServicesAccountCannotChangeTheSchema() {
    assertThatThrownBy(() -> database.sql("create table other (id int)").update())
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> database.sql("drop table staff_session").update())
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  @Tag("MIG-001")
  void theMigrationsAreAppliedToAnEmptyDatabase() {
    assertThat(
            database
                .sql("select count(*) from pg_tables where schemaname = 'public'")
                .query(Integer.class)
                .single())
        .isEqualTo(3);
  }

  private static String text(Object bytes) {
    return new String((byte[]) bytes, StandardCharsets.ISO_8859_1);
  }
}
