package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.domain.Suspension;
import com.kbi.identity.domain.SuspensionCause;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Suspensions in PostgreSQL; rows are only added here. */
public class JdbcSuspensions implements Suspensions {
  /** More accounts than one number can have. */
  private static final int ACCOUNTS = 10;

  private final JdbcClient jdbc;

  /** Creates the suspensions from their collaborators. */
  public JdbcSuspensions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<UUID> openAccounts(UUID subjectId) {
    // The passkey is active from the completion on, and the closing of the account ends it.
    return jdbc.sql(
            "select b.application_id from device_binding b join credential c on c.application_id"
                + " = b.application_id left join retention_state r on r.application_id ="
                + " b.application_id where b.subject_id = :subject and c.state = 'ACTIVE' and"
                + " r.closed_ends_at is null and r.erased_at is null order by b.application_id"
                + " limit :limit")
        .param("subject", subjectId)
        .param("limit", ACCOUNTS)
        .query((row, number) -> row.getObject("application_id", UUID.class))
        .list();
  }

  @Override
  public boolean add(Suspension suspension, Instant at) {
    return jdbc.sql(
                "insert into credential_suspension (suspension_id, application_id, cause, actor,"
                    + " reason_code, started_at) values (:id, :application, :cause, :actor,"
                    + " :reason, :at) on conflict (application_id, cause) where ended_at is null"
                    + " do nothing")
            .param("id", UUID.randomUUID())
            .param("application", suspension.applicationId())
            .param("cause", suspension.cause().name())
            .param("actor", suspension.actor())
            .param("reason", suspension.reasonCode())
            .param("at", Columns.timestamp(at))
            .update()
        == 1;
  }

  @Override
  public boolean suspended(UUID applicationId) {
    return jdbc.sql(
            "select exists (select 1 from credential_suspension where application_id ="
                + " :application and ended_at is null)")
        .param("application", applicationId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public boolean suspendedByOwnerSince(UUID applicationId, Instant since) {
    return jdbc.sql(
            "select exists (select 1 from credential_suspension where application_id ="
                + " :application and cause in ('CUSTOMER', 'SUPPORT') and started_at >= :since)")
        .param("application", applicationId)
        .param("since", Columns.timestamp(since))
        .query(Boolean.class)
        .single();
  }

  @Override
  public void end(UUID applicationId, SuspensionCause cause, Instant at) {
    jdbc.sql(
            "update credential_suspension set ended_at = :at, updated_at = now(), updated_by ="
                + " 'identity' where application_id = :application and cause = :cause and"
                + " ended_at is null")
        .param("application", applicationId)
        .param("cause", cause.name())
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void endAll(UUID applicationId, Instant at) {
    jdbc.sql(
            "update credential_suspension set ended_at = :at, updated_at = now(), updated_by ="
                + " 'identity' where application_id = :application and ended_at is null")
        .param("application", applicationId)
        .param("at", Columns.timestamp(at))
        .update();
  }
}
