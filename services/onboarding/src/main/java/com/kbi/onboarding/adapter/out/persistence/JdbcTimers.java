package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.domain.Timer;
import com.kbi.onboarding.domain.TimerKind;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The durable timers in PostgreSQL. */
public class JdbcTimers implements Timers {
  private final JdbcClient jdbc;

  /** Creates the jdbc timers from its collaborators. */
  public JdbcTimers(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void start(UUID applicationId, Timer timer) {
    jdbc.sql(
            "insert into workflow_timer (application_id, timer_kind, due_at) values"
                + " (:application, :kind, :due) on conflict (application_id, timer_kind) do update"
                + " set due_at = excluded.due_at, updated_at = now()")
        .param("application", applicationId)
        .param("kind", timer.kind().name())
        .param("due", Columns.timestamp(timer.dueAt()))
        .update();
  }

  @Override
  public void cancel(UUID applicationId, TimerKind kind) {
    jdbc.sql(
            "delete from workflow_timer where application_id = :application and timer_kind ="
                + " :kind")
        .param("application", applicationId)
        .param("kind", kind.name())
        .update();
  }

  @Override
  public void cancelAll(UUID applicationId) {
    jdbc.sql("delete from workflow_timer where application_id = :application")
        .param("application", applicationId)
        .update();
  }

  @Override
  public List<TimerKind> due(UUID applicationId, Instant now) {
    return jdbc.sql(
            "select timer_kind from workflow_timer where application_id = :application and due_at"
                + " <= :now order by due_at")
        .param("application", applicationId)
        .param("now", Columns.timestamp(now))
        .query((row, number) -> TimerKind.valueOf(row.getString(1)))
        .list();
  }

  @Override
  public Optional<UUID> claimDue(Instant now) {
    // The lock of the application claims it; another instance passes it over.
    return jdbc.sql(
            "select application_id from application_workflow where application_id in (select"
                + " application_id from workflow_timer where due_at <= :now union all select"
                + " application_id from workflow_command where closed_at is null and next_send_at"
                + " <= :now) limit 1 for update skip locked")
        .param("now", Columns.timestamp(now))
        .query((row, number) -> row.getObject(1, UUID.class))
        .optional();
  }
}
