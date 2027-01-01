package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.model.OwnerCheck;
import com.kbi.identity.application.port.out.OwnerChecks;
import com.kbi.identity.domain.OwnerOutcome;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Results of owner checks in PostgreSQL. */
public class JdbcOwnerChecks implements OwnerChecks {
  private final JdbcClient jdbc;

  /** Creates the owner checks from their collaborators. */
  public JdbcOwnerChecks(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<OwnerCheck> find(UUID applicationId) {
    return jdbc.sql(
            "select command_id, outcome from phone_owner_check where application_id ="
                + " :application")
        .param("application", applicationId)
        .query((row, number) ->
            new OwnerCheck(
                row.getObject("command_id", UUID.class),
                OwnerOutcome.valueOf(row.getString("outcome"))))
        .optional();
  }

  @Override
  public void save(UUID applicationId, OwnerCheck check) {
    jdbc.sql(
            "insert into phone_owner_check (application_id, command_id, outcome) values"
                + " (:application, :command, :outcome) on conflict (application_id) do update set"
                + " command_id = excluded.command_id, outcome = excluded.outcome, updated_at ="
                + " now()")
        .param("application", applicationId)
        .param("command", check.commandId())
        .param("outcome", check.outcome().name())
        .update();
  }
}
