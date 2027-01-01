package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.EarlierStep;
import com.kbi.onboarding.application.port.out.StepRequests;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The idempotency keys of steps in PostgreSQL. */
public class JdbcStepRequests implements StepRequests {
  private final JdbcClient jdbc;

  /** Creates the jdbc step requests from its collaborators. */
  public JdbcStepRequests(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<EarlierStep> find(UUID scope, String key) {
    return jdbc.sql(
            "select fingerprint, application_id, status, next_action, reason_code from"
                + " step_request where scope_id = :scope and idempotency_key = :key")
        .param("scope", scope)
        .param("key", key)
        .query((row, number) ->
            new EarlierStep(
                row.getString("fingerprint"),
                new ApplicationView(
                    row.getObject("application_id", UUID.class),
                    row.getString("status"),
                    row.getString("next_action"),
                    row.getString("reason_code"))))
        .optional();
  }

  @Override
  public void keep(UUID scope, String key, EarlierStep step) {
    var response = step.response();
    jdbc.sql(
            "insert into step_request (scope_id, idempotency_key, fingerprint, application_id,"
                + " status, next_action, reason_code) values (:scope, :key, :fingerprint,"
                + " :application, :status, :action, :reason)")
        .param("scope", scope)
        .param("key", key)
        .param("fingerprint", step.fingerprint())
        .param("application", response.applicationId())
        .param("status", response.status())
        .param("action", response.nextAction())
        .param("reason", response.reasonCode())
        .update();
  }
}
