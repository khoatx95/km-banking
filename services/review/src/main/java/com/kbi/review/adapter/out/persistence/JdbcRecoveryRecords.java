package com.kbi.review.adapter.out.persistence;

import com.kbi.review.application.model.DueRecovery;
import com.kbi.review.application.port.out.RecoveryRecords;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The statuses and the ends of the recovery records in PostgreSQL. */
public class JdbcRecoveryRecords implements RecoveryRecords {
  private static final String UNHELD =
      " from recovery_state r where r.erased_at is null and r.ends_at <= :before and not exists"
          + " (select 1 from retention_state s where s.application_id = r.application_id"
          + " and s.legal_hold)";

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcRecoveryRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void statusApplied(
      UUID recoveryId, UUID applicationId, boolean ended, @Nullable Instant endsAt, long sequence) {
    jdbc.sql(
            "insert into recovery_state (recovery_id, application_id, ended, ends_at,"
                + " status_sequence) values (:recovery, :application, :ended,"
                + " cast(:ends as timestamptz), :sequence) on conflict (recovery_id) do update set"
                + " ended = excluded.ended, ends_at = excluded.ends_at,"
                + " status_sequence = excluded.status_sequence, updated_at = now()"
                + " where recovery_state.status_sequence < excluded.status_sequence")
        .param("recovery", recoveryId)
        .param("application", applicationId)
        .param("ended", ended)
        .param("ends", Columns.timestamp(endsAt))
        .param("sequence", sequence)
        .update();
  }

  @Override
  public boolean ended(UUID recoveryId) {
    return jdbc.sql("select ended from recovery_state where recovery_id = :recovery")
        .param("recovery", recoveryId)
        .query(Boolean.class)
        .optional()
        .orElse(false);
  }

  @Override
  public List<DueRecovery> due(Instant now, int limit) {
    return jdbc.sql(
            "select r.recovery_id, r.application_id" + UNHELD + " order by r.ends_at limit :limit")
        .param("before", Columns.timestamp(now))
        .param("limit", limit)
        .query((row, number) ->
            new DueRecovery(
                row.getObject("recovery_id", UUID.class),
                row.getObject("application_id", UUID.class)))
        .list();
  }

  @Override
  public boolean erase(UUID recoveryId) {
    return jdbc.sql("select erase_recovery(:recovery)")
        .param("recovery", recoveryId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public int overdue(Instant endedBefore) {
    return jdbc.sql("select count(*)" + UNHELD)
        .param("before", Columns.timestamp(endedBefore))
        .query(Integer.class)
        .single();
  }
}
