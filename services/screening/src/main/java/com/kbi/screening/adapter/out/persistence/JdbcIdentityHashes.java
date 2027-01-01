package com.kbi.screening.adapter.out.persistence;

import com.kbi.screening.application.port.out.IdentityHashes;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The keyed identity numbers of the applications. */
public class JdbcIdentityHashes implements IdentityHashes {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcIdentityHashes(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void lock(String numberHash) {
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:hash, 0))")
        .param("hash", numberHash)
        .query((row, number) -> 0)
        .list();
  }

  @Override
  public void record(UUID applicationId, String numberHash) {
    jdbc.sql(
            "insert into identity_hash (application_id, number_hash) values (:application, :hash)"
                + " on conflict (application_id) do update set number_hash = excluded.number_hash,"
                + " updated_at = now()")
        .param("application", applicationId)
        .param("hash", numberHash)
        .update();
  }

  @Override
  public long otherOpen(String numberHash, UUID applicationId) {
    return jdbc.sql(
            "select count(*) from identity_hash where number_hash = :hash and application_id <>"
                + " :application and not closed")
        .param("hash", numberHash)
        .param("application", applicationId)
        .query(Long.class)
        .single();
  }

  @Override
  public void statusApplied(UUID applicationId, boolean closed, long sequence) {
    jdbc.sql(
            "insert into identity_hash (application_id, closed, status_sequence) values"
                + " (:application, :closed, :sequence) on conflict (application_id) do update set"
                + " closed = excluded.closed, status_sequence = excluded.status_sequence,"
                + " updated_at = now() where identity_hash.status_sequence <"
                + " excluded.status_sequence")
        .param("application", applicationId)
        .param("closed", closed)
        .param("sequence", sequence)
        .update();
  }
}
