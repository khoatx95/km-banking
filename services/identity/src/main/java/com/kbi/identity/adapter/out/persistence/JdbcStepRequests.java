package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.model.EarlierStep;
import com.kbi.identity.application.port.out.StepRequests;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The idempotency keys of steps in PostgreSQL. */
public class JdbcStepRequests implements StepRequests {
  private final JdbcClient jdbc;

  /** Creates the step requests from their collaborators. */
  public JdbcStepRequests(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<EarlierStep> find(UUID scope, String key) {
    return jdbc.sql(
            "select fingerprint, response from step_request where scope_id = :scope and"
                + " idempotency_key = :key")
        .param("scope", scope)
        .param("key", key)
        .query((row, number) ->
            new EarlierStep(row.getString("fingerprint"), row.getString("response")))
        .optional();
  }

  @Override
  public void keep(UUID scope, String key, EarlierStep step) {
    jdbc.sql(
            "insert into step_request (scope_id, idempotency_key, fingerprint, response) values"
                + " (:scope, :key, :fingerprint, :response)")
        .param("scope", scope)
        .param("key", key)
        .param("fingerprint", step.fingerprint())
        .param("response", step.response())
        .update();
  }
}
