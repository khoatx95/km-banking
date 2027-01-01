package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.model.OpenCommand;
import com.kbi.onboarding.application.port.out.Commands;
import com.kbi.onboarding.domain.Step;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The commands of applications in PostgreSQL. */
public class JdbcCommands implements Commands {
  private static final String SELECT =
      "select command_id, step, sent_count, opened_at from workflow_command where application_id ="
          + " :application and closed_at is null";

  private final JdbcClient jdbc;

  /** Creates the jdbc commands from its collaborators. */
  public JdbcCommands(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void open(UUID applicationId, OpenCommand command, @Nullable Instant nextSend) {
    jdbc.sql(
            "insert into workflow_command (command_id, application_id, step, sent_count,"
                + " opened_at, next_send_at) values (:command, :application, :step, :sent,"
                + " :opened, cast(:next as timestamptz))")
        .param("command", command.commandId())
        .param("application", applicationId)
        .param("step", command.step().name())
        .param("sent", command.sent())
        .param("opened", Columns.timestamp(command.openedAt()))
        .param("next", Columns.timestamp(nextSend))
        .update();
  }

  @Override
  public Optional<OpenCommand> open(UUID applicationId, UUID commandId) {
    return jdbc.sql(SELECT + " and command_id = :command")
        .param("application", applicationId)
        .param("command", commandId)
        .query((row, number) -> command(row))
        .optional();
  }

  @Override
  public List<OpenCommand> due(UUID applicationId, Instant now) {
    return jdbc.sql(SELECT + " and next_send_at <= :now order by step")
        .param("application", applicationId)
        .param("now", Columns.timestamp(now))
        .query((row, number) -> command(row))
        .list();
  }

  @Override
  public void sent(UUID commandId, Instant nextSend) {
    jdbc.sql(
            "update workflow_command set sent_count = sent_count + 1, next_send_at = :next,"
                + " updated_at = now() where command_id = :command")
        .param("command", commandId)
        .param("next", Columns.timestamp(nextSend))
        .update();
  }

  @Override
  public void close(UUID applicationId, Step step, Instant now) {
    jdbc.sql(
            "update workflow_command set closed_at = :now, updated_at = now() where"
                + " application_id = :application and step = :step and closed_at is null")
        .param("application", applicationId)
        .param("step", step.name())
        .param("now", Columns.timestamp(now))
        .update();
  }

  @Override
  public void closeAll(UUID applicationId, Instant now) {
    jdbc.sql(
            "update workflow_command set closed_at = :now, updated_at = now() where"
                + " application_id = :application and closed_at is null")
        .param("application", applicationId)
        .param("now", Columns.timestamp(now))
        .update();
  }

  private static OpenCommand command(ResultSet row) throws SQLException {
    return new OpenCommand(
        row.getObject("command_id", UUID.class),
        Step.valueOf(row.getString("step")),
        row.getInt("sent_count"),
        row.getObject("opened_at", OffsetDateTime.class).toInstant());
  }
}
