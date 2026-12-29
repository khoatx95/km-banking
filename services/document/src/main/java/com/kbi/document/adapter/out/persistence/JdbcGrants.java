package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.port.out.Grants;
import com.kbi.document.domain.ReadGrant;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The grants in PostgreSQL. One update uses a grant up, so that it works once. */
public class JdbcGrants implements Grants {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcGrants(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(String hash, ReadGrant grant) {
    jdbc.sql(
            "insert into read_grant (grant_hash, application_id, file_id, reader, purpose,"
                + " expires_at) values (:hash, :application, :file, :reader, :purpose, :expires)")
        .param("hash", hash)
        .param("application", grant.applicationId())
        .param("file", grant.fileId())
        .param("reader", grant.reader())
        .param("purpose", grant.purpose())
        .param("expires", Columns.timestamp(grant.expiresAt()))
        .update();
  }

  @Override
  public Optional<ReadGrant> use(String hash, String reader, Instant now) {
    return jdbc.sql(
            "update read_grant set used_at = :now, updated_at = now() where grant_hash = :hash and"
                + " reader = :reader and used_at is null and expires_at > :now"
                + " returning application_id, file_id, reader, purpose, expires_at")
        .param("hash", hash)
        .param("reader", reader)
        .param("now", Columns.timestamp(now))
        .query((row, number) ->
            new ReadGrant(
                row.getObject("application_id", UUID.class),
                row.getObject("file_id", UUID.class),
                row.getString("reader"),
                row.getString("purpose"),
                row.getObject("expires_at", OffsetDateTime.class).toInstant()))
        .optional();
  }
}
