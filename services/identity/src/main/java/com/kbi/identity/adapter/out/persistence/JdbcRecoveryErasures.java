package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.RecoveryErasures;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Removes expired and cancelled recoveries. */
public class JdbcRecoveryErasures implements RecoveryErasures {
  private final JdbcClient jdbc;

  /** Creates it from its collaborators. */
  public JdbcRecoveryErasures(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static final String UNFINISHED =
      " from recovery r where r.status in ('EXPIRED', 'CANCELLED') and not exists (select 1 from"
          + " retention_state h where h.application_id = r.application_id and h.legal_hold)";

  @Override
  public List<UUID> due(int limit) {
    return jdbc.sql(
            "select r.recovery_id"
                + UNFINISHED
                + " and r.ended_at <= now() - interval '30 days' order by r.ended_at limit :limit")
        .param("limit", limit)
        .query((row, number) -> row.getObject(1, UUID.class))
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
  public long overdue() {
    return jdbc.sql(
            "select count(*)" + UNFINISHED + " and r.ended_at <= now() - interval '31 days'")
        .query(Long.class)
        .single();
  }
}
