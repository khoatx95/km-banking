package com.kbi.console.adapter.out.persistence;

import com.kbi.console.application.model.Session;
import com.kbi.console.application.model.Tokens;
import com.kbi.console.application.port.out.Sessions;
import com.kbi.console.domain.Person;
import com.kbi.console.domain.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The sessions of staff in the console database. */
public class JdbcSessions implements Sessions {
  private final JdbcClient jdbc;
  private final ColumnCipher cipher;

  /** Creates the repository. */
  public JdbcSessions(JdbcClient jdbc, ColumnCipher cipher) {
    this.jdbc = jdbc;
    this.cipher = cipher;
  }

  @Override
  public void create(String id, Session session, Tokens tokens) {
    byte[] row = ColumnCipher.hash(id);
    jdbc.sql(
            """
            insert into staff_session (id_hash, subject, display_name, role_names, form_token,
                access_token, refresh_token, access_expires_at, authenticated_at, last_seen_at)
            values (:row, :subject, :name, :roles, :form, :access, :refresh, :expires,
                :authenticated, :seen)
            """)
        .param("row", row)
        .param("subject", session.person().subject())
        .param("name", session.person().name())
        .param(
            "roles",
            session.person().roles().stream()
                .map(Role::key)
                .sorted()
                .collect(Collectors.joining(",")))
        .param("form", session.formToken())
        .param("access", cipher.seal(tokens.access(), row))
        .param("refresh", cipher.seal(tokens.refresh(), row))
        .param("expires", Timestamp.from(tokens.accessExpiresAt()))
        .param("authenticated", Timestamp.from(session.authenticatedAt()))
        .param("seen", Timestamp.from(session.lastSeenAt()))
        .update();
  }

  @Override
  public Optional<Session> find(String id) {
    return jdbc.sql(
            """
            select subject, display_name, role_names, form_token, authenticated_at, last_seen_at
            from staff_session where id_hash = :row
            """)
        .param("row", ColumnCipher.hash(id))
        .query((row, number) -> session(row))
        .optional();
  }

  @Override
  public void seen(String id, Instant at) {
    jdbc.sql(
            """
            update staff_session set last_seen_at = :seen, updated_at = now()
            where id_hash = :row
            """)
        .param("seen", Timestamp.from(at))
        .param("row", ColumnCipher.hash(id))
        .update();
  }

  @Override
  public Optional<Tokens> tokensForRenewal(String id) {
    byte[] row = ColumnCipher.hash(id);
    return jdbc.sql(
            """
            select access_token, refresh_token, access_expires_at from staff_session
            where id_hash = :row for update
            """)
        .param("row", row)
        .query((result, number) -> tokens(result, row))
        .optional();
  }

  @Override
  public void renewed(String id, Tokens tokens) {
    byte[] row = ColumnCipher.hash(id);
    jdbc.sql(
            """
            update staff_session set access_token = :access, refresh_token = :refresh,
                access_expires_at = :expires, updated_at = now()
            where id_hash = :row
            """)
        .param("access", cipher.seal(tokens.access(), row))
        .param("refresh", cipher.seal(tokens.refresh(), row))
        .param("expires", Timestamp.from(tokens.accessExpiresAt()))
        .param("row", row)
        .update();
  }

  @Override
  public Optional<Tokens> remove(String id) {
    byte[] row = ColumnCipher.hash(id);
    return jdbc.sql(
            """
            delete from staff_session where id_hash = :row
            returning access_token, refresh_token, access_expires_at
            """)
        .param("row", row)
        .query((result, number) -> tokens(result, row))
        .optional();
  }

  @Override
  public int removeEnded(Instant seenBefore, Instant authenticatedBefore) {
    return jdbc.sql(
            """
            delete from staff_session
            where last_seen_at <= :seen or authenticated_at <= :authenticated
            """)
        .param("seen", Timestamp.from(seenBefore))
        .param("authenticated", Timestamp.from(authenticatedBefore))
        .update();
  }

  private static Session session(ResultSet row) throws SQLException {
    var roles = Role.of(Arrays.asList(row.getString("role_names").split(",")));
    return new Session(
        new Person(row.getString("subject"), row.getString("display_name"), roles),
        row.getString("form_token"),
        row.getTimestamp("authenticated_at").toInstant(),
        row.getTimestamp("last_seen_at").toInstant());
  }

  private Tokens tokens(ResultSet result, byte[] row) throws SQLException {
    return new Tokens(
        cipher.open(result.getBytes("access_token"), row),
        cipher.open(result.getBytes("refresh_token"), row),
        result.getTimestamp("access_expires_at").toInstant());
  }
}
