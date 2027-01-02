package com.kbi.notification.adapter.out.persistence;

import com.kbi.notification.application.model.KnownRecovery;
import com.kbi.notification.application.model.UnreachedWait;
import com.kbi.notification.application.port.out.Recoveries;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The recoveries in PostgreSQL. */
public class JdbcRecoveries implements Recoveries {
  private final JdbcClient jdbc;

  /** Creates the recoveries from the database. */
  public JdbcRecoveries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<String> moved(UUID recoveryId, UUID applicationId, String status, long sequence) {
    var before =
        jdbc.sql(
                "select status, status_sequence from recovery"
                    + " where recovery_id = :recovery for update")
            .param("recovery", recoveryId)
            .query(
                (row, number) -> new Row(row.getString("status"), row.getLong("status_sequence")))
            .optional();
    if (before.isPresent() && before.get().sequence() >= sequence) {
      return Optional.of(status);
    }
    jdbc.sql(
            "insert into recovery (recovery_id, application_id, status, status_sequence) values"
                + " (:recovery, :application, :status, :sequence) on conflict (recovery_id) do"
                + " update set application_id = :application, status = :status,"
                + " status_sequence = :sequence, updated_at = now()")
        .param("recovery", recoveryId)
        .param("application", applicationId)
        .param("status", status)
        .param("sequence", sequence)
        .update();
    return before.map(Row::status);
  }

  @Override
  public KnownRecovery keepTarget(UUID recoveryId, String deviceToken) {
    return jdbc.sql(
            "insert into recovery (recovery_id, push_token) values (:recovery, :token)"
                + " on conflict (recovery_id) do update set push_token = :token,"
                + " updated_at = now() returning status, application_id")
        .param("recovery", recoveryId)
        .param("token", deviceToken)
        .query((row, number) ->
            new KnownRecovery(row.getString("status"), row.getObject("application_id", UUID.class)))
        .single();
  }

  @Override
  public Optional<String> takeTarget(UUID recoveryId) {
    var token =
        jdbc.sql(
                "select push_token from recovery"
                    + " where recovery_id = :recovery and push_token is not null for update")
            .param("recovery", recoveryId)
            .query(String.class)
            .optional();
    jdbc.sql(
            "update recovery set push_token = null, updated_at = now()"
                + " where recovery_id = :recovery and push_token is not null")
        .param("recovery", recoveryId)
        .update();
    return token;
  }

  @Override
  public List<UnreachedWait> unreached(Instant toldBefore, int most) {
    // One round at a time: the next follows only when the last one has no try left.
    return jdbc.sql(
            "select r.recovery_id, r.application_id from recovery r"
                + " where r.status = 'WAITING'"
                + " and not exists (select 1 from message m join delivery_attempt a"
                + " on a.message_id = m.id where m.recovery_id = r.recovery_id"
                + " and m.kind = 'RECOVERY_WAITING' and a.state in ('SENT', 'DUE'))"
                + " and (select max(m.created_at) from message m"
                + " where m.recovery_id = r.recovery_id and m.kind = 'RECOVERY_WAITING')"
                + " <= :before order by r.recovery_id limit :most for update of r skip locked")
        .param("before", Columns.timestamp(toldBefore))
        .param("most", most)
        .query((row, number) ->
            new UnreachedWait(
                row.getObject("recovery_id", UUID.class),
                row.getObject("application_id", UUID.class)))
        .list();
  }

  private record Row(String status, long sequence) {}
}
