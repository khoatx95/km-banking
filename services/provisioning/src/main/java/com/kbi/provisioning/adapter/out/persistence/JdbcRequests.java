package com.kbi.provisioning.adapter.out.persistence;

import com.kbi.provisioning.application.model.OpeningStatus;
import com.kbi.provisioning.application.port.out.Requests;
import com.kbi.provisioning.domain.BankRecords;
import com.kbi.provisioning.domain.Command;
import com.kbi.provisioning.domain.ProvisioningRequest;
import com.kbi.provisioning.domain.RequestState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The requests and their tries in PostgreSQL. */
public class JdbcRequests implements Requests {
  private final JdbcClient jdbc;

  /** Creates the requests from the database. */
  public JdbcRequests(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<ProvisioningRequest> lock(UUID applicationId) {
    return jdbc.sql(
            "select application_id, command_id, decision_id, terms_digest, screened_at, state,"
                + " customer_reference, account_reference, tries, attempts, published,"
                + " held_until, cooling_until from provisioning_request"
                + " where application_id = :application for update")
        .param("application", applicationId)
        .query((row, number) -> read(row))
        .optional();
  }

  @Override
  public Optional<OpeningStatus> status(UUID applicationId) {
    return jdbc.sql(
            "select r.state, r.tries, a.outcome, a.finished_at from provisioning_request r"
                + " left join lateral (select outcome, finished_at from provisioning_attempt"
                + " where application_id = r.application_id and outcome is not null"
                + " order by attempt_number desc limit 1) a on true"
                + " where r.application_id = :application")
        .param("application", applicationId)
        .query((row, number) ->
            new OpeningStatus(
                RequestState.valueOf(row.getString("state")),
                row.getInt("tries"),
                row.getString("outcome"),
                optional(row.getTimestamp("finished_at"))))
        .optional();
  }

  @Override
  public void save(ProvisioningRequest request) {
    var command = request.command();
    var records = request.records();
    var progress = request.progress();
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("application", request.applicationId());
    values.put("command", command.commandId());
    values.put("decision", command.decisionId());
    values.put("digest", command.termsDigest());
    values.put("screened", Columns.timestamp(command.screenedAt()));
    values.put("state", request.state().name());
    values.put("customer", records.customer());
    values.put("account", records.account());
    values.put("tries", progress.tries());
    values.put("attempts", progress.attempts());
    values.put("published", progress.published());
    values.put("held", Columns.timestamp(progress.heldUntil()));
    values.put("cooling", Columns.timestamp(progress.coolingUntil()));
    jdbc.sql(
            "insert into provisioning_request (application_id, command_id, decision_id,"
                + " terms_digest, screened_at, state, customer_reference, account_reference,"
                + " tries, attempts, published, held_until, cooling_until) values (:application,"
                + " :command, :decision, :digest, :screened, :state, :customer, :account, :tries,"
                + " :attempts, :published, :held, :cooling)"
                + " on conflict (application_id) do update set command_id = :command,"
                + " decision_id = :decision, terms_digest = :digest, screened_at = :screened,"
                + " state = :state, customer_reference = :customer,"
                + " account_reference = :account, tries = :tries, attempts = :attempts,"
                + " published = :published, held_until = :held, cooling_until = :cooling,"
                + " updated_at = now()")
        .params(values)
        .update();
  }

  @Override
  public void started(ProvisioningRequest request, Instant at) {
    jdbc.sql(
            "insert into provisioning_attempt (application_id, attempt_number, command_id,"
                + " started_at) values (:application, :number, :command, :at)")
        .param("application", request.applicationId())
        .param("number", request.progress().attempts())
        .param("command", request.command().commandId())
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void finished(ProvisioningRequest request, String outcome, Instant at) {
    jdbc.sql(
            "update provisioning_attempt set outcome = :outcome, finished_at = :at,"
                + " updated_at = now() where application_id = :application"
                + " and attempt_number = :number")
        .param("outcome", outcome)
        .param("at", Columns.timestamp(at))
        .param("application", request.applicationId())
        .param("number", request.progress().attempts())
        .update();
  }

  private static ProvisioningRequest read(ResultSet row) throws SQLException {
    var command =
        new Command(
            row.getObject("command_id", UUID.class),
            row.getObject("decision_id", UUID.class),
            row.getString("terms_digest"),
            optional(row.getTimestamp("screened_at")));
    var progress =
        new ProvisioningRequest.Progress(
            row.getInt("tries"),
            row.getInt("attempts"),
            row.getLong("published"),
            optional(row.getTimestamp("held_until")),
            optional(row.getTimestamp("cooling_until")));
    return new ProvisioningRequest(
        row.getObject("application_id", UUID.class),
        command,
        RequestState.valueOf(row.getString("state")),
        new BankRecords(row.getString("customer_reference"), row.getString("account_reference")),
        progress);
  }

  private static @Nullable Instant optional(@Nullable Timestamp column) {
    return column == null ? null : Columns.instant(column);
  }
}
