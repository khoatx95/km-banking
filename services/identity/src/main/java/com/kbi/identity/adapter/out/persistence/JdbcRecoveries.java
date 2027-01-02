package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryEvent;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.WarningSign;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The recoveries in the database of identity. */
public class JdbcRecoveries implements Recoveries {
  private final JdbcClient jdbc;

  /** Creates it from its collaborators. */
  public JdbcRecoveries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Recovery> find(UUID recoveryId) {
    return jdbc.sql("select * from recovery where recovery_id = :id")
        .param("id", recoveryId)
        .query(RecoveryRows::recovery)
        .optional();
  }

  @Override
  public Optional<Recovery> openOf(UUID subjectId) {
    return jdbc.sql(
            "select * from recovery where subject_id = :subject and status in ('STARTED',"
                + " 'CHECKING', 'IN_REVIEW', 'WAITING')")
        .param("subject", subjectId)
        .query(RecoveryRows::recovery)
        .optional();
  }

  @Override
  public boolean startedBy(UUID verificationId) {
    return jdbc.sql("select exists (select 1 from recovery where verification_id = :id)")
        .param("id", verificationId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public void add(Recovery recovery, UUID verificationId) {
    jdbc.sql(
            "insert into recovery (recovery_id, subject_id, application_id, verification_id,"
                + " status, status_version, status_since, sign_other_device, sign_repeated,"
                + " sign_every_case, created_at) values (:id, :subject, :application,"
                + " :verification, :status, :version, :since, :other, :repeated, :every, :since)")
        .param("id", recovery.id())
        .param("subject", recovery.subjectId())
        .param("application", recovery.applicationId())
        .param("verification", verificationId)
        .param("status", recovery.status().name())
        .param("version", recovery.version())
        .param("since", Columns.timestamp(recovery.state().since()))
        .param("other", recovery.signs().contains(WarningSign.OTHER_DEVICE))
        .param("repeated", recovery.signs().contains(WarningSign.REPEATED))
        .param("every", recovery.signs().contains(WarningSign.EVERY_CASE))
        .update();
  }

  @Override
  public void save(Recovery recovery) {
    var objection = recovery.objection();
    var decision = recovery.decision();
    jdbc.sql(
            "update recovery set status = :status, status_version = :version, status_since ="
                + " :since, confirmed_at = cast(:confirmed as timestamptz), objection_source ="
                + " :source, objection_at = cast(:objected as timestamptz), objection_during_wait ="
                + " cast(:waiting as boolean), objection_staff = :staff, consent_id = cast(:consent"
                + " as uuid), review_outcome = :outcome, ended_at = cast(:ended as timestamptz),"
                + " updated_at = now() where recovery_id = :id")
        .param("id", recovery.id())
        .param("status", recovery.status().name())
        .param("version", recovery.version())
        .param("since", Columns.timestamp(recovery.state().since()))
        .param("confirmed", Columns.timestamp(recovery.confirmedAt()))
        .param("source", objection == null ? null : objection.source().name())
        .param("objected", objection == null ? null : Columns.timestamp(objection.at()))
        .param("waiting", objection == null ? null : objection.duringWait())
        .param("staff", objection == null ? null : objection.staff())
        .param("consent", recovery.consentId())
        .param("outcome", decision == null ? null : decision.name())
        .param(
            "ended",
            recovery.status().terminal() ? Columns.timestamp(recovery.state().since()) : null)
        .update();
  }

  @Override
  public int unfinishedSince(UUID subjectId, Instant since) {
    return jdbc.sql(
            "select count(*) from recovery where subject_id = :subject and status in"
                + " ('REJECTED', 'EXPIRED', 'CANCELLED') and ended_at > :since")
        .param("subject", subjectId)
        .param("since", Columns.timestamp(since))
        .query(Integer.class)
        .single();
  }

  @Override
  public void history(
      Recovery before, RecoveryEvent event, @Nullable RecoveryStatus to, Instant at) {
    jdbc.sql(
            "insert into recovery_transition (transition_id, recovery_id, status_version,"
                + " from_status, event_name, to_status, occurred_at) values (:transition, :id,"
                + " :version, :from, :event, :to, :at)")
        .param("transition", UUID.randomUUID())
        .param("id", before.id())
        .param("version", to == null ? before.version() : before.version() + 1)
        .param("from", before.status().name())
        .param("event", event.name())
        .param("to", to == null ? null : to.name())
        .param("at", Columns.timestamp(at))
        .update();
  }
}
