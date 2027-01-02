package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.model.OpenRecoveryCommand;
import com.kbi.identity.application.model.OwnerCheckTask;
import com.kbi.identity.application.port.out.RecoveryCommands;
import com.kbi.identity.domain.RecoveryWork;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The commands of the recoveries. */
public class JdbcRecoveryCommands implements RecoveryCommands {
  private final JdbcClient jdbc;

  /** Creates it from its collaborators. */
  public JdbcRecoveryCommands(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void open(UUID recoveryId, OpenRecoveryCommand command, Instant nextSend) {
    jdbc.sql(
            "insert into recovery_command (command_id, recovery_id, step, sent_count, opened_at,"
                + " next_send_at) values (:id, :recovery, :step, :sent, now(), :next)")
        .param("id", command.commandId())
        .param("recovery", recoveryId)
        .param("step", command.step().name())
        .param("sent", command.sent())
        .param("next", Columns.timestamp(nextSend))
        .update();
  }

  @Override
  public boolean isOpen(UUID recoveryId, UUID commandId, RecoveryWork.Step step) {
    return jdbc.sql(
            "select exists (select 1 from recovery_command where command_id = :id and"
                + " recovery_id = :recovery and step = :step and closed_at is null)")
        .param("id", commandId)
        .param("recovery", recoveryId)
        .param("step", step.name())
        .query(Boolean.class)
        .single();
  }

  @Override
  public void close(UUID recoveryId, RecoveryWork.Step step) {
    jdbc.sql(
            "update recovery_command set closed_at = now(), updated_at = now() where recovery_id"
                + " = :recovery and step = :step and closed_at is null")
        .param("recovery", recoveryId)
        .param("step", step.name())
        .update();
  }

  @Override
  public void closeAll(UUID recoveryId) {
    jdbc.sql(
            "update recovery_command set closed_at = now(), updated_at = now() where recovery_id"
                + " = :recovery and closed_at is null")
        .param("recovery", recoveryId)
        .update();
  }

  @Override
  public List<OpenRecoveryCommand> due(UUID recoveryId, Instant now) {
    return jdbc.sql(
            "select command_id, step, sent_count from recovery_command where recovery_id ="
                + " :recovery and closed_at is null and next_send_at <= :now and step <>"
                + " 'OWNER_CHECK' order by step")
        .param("recovery", recoveryId)
        .param("now", Columns.timestamp(now))
        .query((row, number) ->
            new OpenRecoveryCommand(
                row.getObject("command_id", UUID.class),
                RecoveryWork.Step.valueOf(row.getString("step")),
                row.getInt("sent_count")))
        .list();
  }

  @Override
  public void sent(UUID commandId, Instant nextSend) {
    jdbc.sql(
            "update recovery_command set sent_count = sent_count + 1, next_send_at = :next,"
                + " updated_at = now() where command_id = :id")
        .param("id", commandId)
        .param("next", Columns.timestamp(nextSend))
        .update();
  }

  @Override
  public Optional<OwnerCheckTask> claimOwnerCheck(Instant now) {
    var due =
        jdbc.sql(
                "select command_id, recovery_id, sent_count from recovery_command where step ="
                    + " 'OWNER_CHECK' and closed_at is null and next_send_at <= :now order by"
                    + " next_send_at limit 1 for update skip locked")
            .param("now", Columns.timestamp(now))
            .query((row, number) ->
                Map.entry(
                    new OwnerCheckTask(
                        row.getObject("recovery_id", UUID.class),
                        row.getObject("command_id", UUID.class)),
                    row.getInt("sent_count")))
            .optional();
    due.ifPresent(found ->
        sent(found.getKey().commandId(), now.plus(RecoveryWork.resendAfter(found.getValue() + 1))));
    return due.map(Map.Entry::getKey);
  }
}
