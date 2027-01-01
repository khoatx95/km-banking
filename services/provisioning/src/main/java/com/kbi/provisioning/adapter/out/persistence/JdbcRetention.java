package com.kbi.provisioning.adapter.out.persistence;

import com.kbi.provisioning.application.port.out.RetentionRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Record periods and legal holds in PostgreSQL. */
public class JdbcRetention implements RetentionRepository {
  private final JdbcClient jdbc;

  /** Creates the jdbc retention from its collaborators. */
  public JdbcRetention(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void statusApplied(UUID applicationId, @Nullable Instant endsAt, long sequence) {
    jdbc.sql(
            "insert into retention_state (application_id, status_ends_at, status_sequence) values"
                + " (:application, cast(:ends as timestamptz), :sequence)"
                + " on conflict (application_id) do update set status_ends_at ="
                + " excluded.status_ends_at, status_sequence = excluded.status_sequence,"
                + " updated_at = now() where retention_state.status_sequence <"
                + " excluded.status_sequence")
        .param("application", applicationId)
        .param("ends", Columns.timestamp(endsAt))
        .param("sequence", sequence)
        .update();
  }

  @Override
  public void closed(UUID applicationId, Instant endsAt) {
    jdbc.sql(
            "insert into retention_state (application_id, closed_ends_at) values"
                + " (:application, :ends) on conflict (application_id) do update set"
                + " closed_ends_at = excluded.closed_ends_at, updated_at = now()")
        .param("application", applicationId)
        .param("ends", Columns.timestamp(endsAt))
        .update();
  }

  @Override
  public boolean hold(UUID applicationId, boolean placed, long sequence) {
    return jdbc.sql(
                "insert into retention_state (application_id, legal_hold, hold_sequence) values"
                    + " (:application, :placed, :sequence) on conflict (application_id) do update"
                    + " set legal_hold = excluded.legal_hold, hold_sequence ="
                    + " excluded.hold_sequence, updated_at = now() where"
                    + " retention_state.hold_sequence < excluded.hold_sequence")
            .param("application", applicationId)
            .param("placed", placed)
            .param("sequence", sequence)
            .update()
        == 1;
  }

  @Override
  public List<UUID> due(Instant now, int limit) {
    return jdbc.sql(
            "select application_id from retention_state where erased_at is null and not legal_hold"
                + " and coalesce(closed_ends_at, status_ends_at) <= :now"
                + " order by coalesce(closed_ends_at, status_ends_at) limit :limit")
        .param("now", Columns.timestamp(now))
        .param("limit", limit)
        .query((row, number) -> row.getObject("application_id", UUID.class))
        .list();
  }

  @Override
  public boolean erase(UUID applicationId) {
    return jdbc.sql("select erase_application(:application)")
        .param("application", applicationId)
        .query(Boolean.class)
        .single();
  }
}
