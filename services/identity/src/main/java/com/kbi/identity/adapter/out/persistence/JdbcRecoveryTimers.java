package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.domain.RecoveryWork;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The durable timers of the recoveries. */
public class JdbcRecoveryTimers implements RecoveryTimers {
  private final JdbcClient jdbc;

  /** Creates it from its collaborators. */
  public JdbcRecoveryTimers(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void start(UUID recoveryId, RecoveryWork.TimerKind kind, Instant dueAt) {
    jdbc.sql(
            "insert into recovery_timer (recovery_id, kind, due_at) values (:id, :kind, :due) on"
                + " conflict (recovery_id, kind) do update set due_at = excluded.due_at,"
                + " updated_at = now()")
        .param("id", recoveryId)
        .param("kind", kind.name())
        .param("due", Columns.timestamp(dueAt))
        .update();
  }

  @Override
  public boolean running(UUID recoveryId, RecoveryWork.TimerKind kind) {
    return jdbc.sql(
            "select exists (select 1 from recovery_timer where recovery_id = :id and kind ="
                + " :kind)")
        .param("id", recoveryId)
        .param("kind", kind.name())
        .query(Boolean.class)
        .single();
  }

  @Override
  public void cancel(UUID recoveryId, RecoveryWork.TimerKind kind) {
    jdbc.sql("delete from recovery_timer where recovery_id = :id and kind = :kind")
        .param("id", recoveryId)
        .param("kind", kind.name())
        .update();
  }

  @Override
  public void cancelAll(UUID recoveryId) {
    jdbc.sql("delete from recovery_timer where recovery_id = :id").param("id", recoveryId).update();
  }

  @Override
  public List<RecoveryWork.TimerKind> due(UUID recoveryId, Instant now) {
    return jdbc.sql(
            "select kind from recovery_timer where recovery_id = :id and due_at <= :now order by"
                + " due_at")
        .param("id", recoveryId)
        .param("now", Columns.timestamp(now))
        .query((row, number) -> RecoveryWork.TimerKind.valueOf(row.getString(1)))
        .list();
  }

  @Override
  public Optional<UUID> claimDue(Instant now, boolean replacing) {
    // The lock of the customer claims the recovery; another instance passes it over.
    return jdbc.sql(
            "select r.recovery_id from recovery r join subject s on s.subject_id = r.subject_id"
                + " where r.recovery_id in (select recovery_id from recovery_timer where due_at"
                + " <= :now and (:replacing or kind <> 'REPLACEMENT') union all select"
                + " recovery_id from recovery_command where closed_at is null and next_send_at <="
                + " :now and step <> 'OWNER_CHECK') limit 1 for update of s skip locked")
        .param("now", Columns.timestamp(now))
        .param("replacing", replacing)
        .query((row, number) -> row.getObject(1, UUID.class))
        .optional();
  }
}
