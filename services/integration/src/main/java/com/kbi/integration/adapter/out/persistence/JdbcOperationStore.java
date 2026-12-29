package com.kbi.integration.adapter.out.persistence;

import com.kbi.integration.application.port.out.OperationStore;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.Reply;
import com.kbi.integration.domain.StoredOperation;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The operations in PostgreSQL. */
public class JdbcOperationStore implements OperationStore {
  private static final String SELECT =
      "select operation_id, application_id, operation_name, provider_name, caller,"
          + " caller_reference, outcome, provider_reference, attempts, started_at from"
          + " provider_operation";
  private static final String BY_REFERENCE =
      SELECT
          + " where operation_name = :operation and caller = :caller"
          + " and caller_reference = :reference and not safe_to_repeat";
  private static final String BY_PROVIDER_REFERENCE =
      SELECT
          + " where provider_name = :provider and provider_reference = :reference"
          + " and operation_name = :operation";
  private static final String RUNNING =
      SELECT
          + " where outcome is null and started_at < :before order by started_at limit 100"
          + " for update skip locked";

  private final JdbcClient jdbc;

  /** Creates the operation store from its collaborators. */
  public JdbcOperationStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean start(StoredOperation operation) {
    return jdbc.sql(
                "insert into provider_operation (operation_id, application_id, operation_name,"
                    + " safe_to_repeat, provider_name, caller, caller_reference, started_at) values"
                    + " (:id, :application, :operation, :safe, :provider, :caller, :reference,"
                    + " :started) on conflict do nothing")
            .param("id", operation.id())
            .param("application", operation.applicationId())
            .param("operation", operation.operation().name())
            .param("safe", operation.operation().safeToRepeat())
            .param("provider", operation.provider())
            .param("caller", operation.caller())
            .param("reference", operation.reference())
            .param("started", Columns.timestamp(operation.startedAt()))
            .update()
        == 1;
  }

  @Override
  public boolean finish(StoredOperation operation, Reply<?> reply, Duration took) {
    return jdbc.sql(
                "update provider_operation set outcome = :outcome, provider_reference ="
                    + " :providerReference, attempts = :attempts, duration_ms = :took,"
                    + " updated_at = now() where operation_id = :id and outcome is null")
            .param("outcome", reply.outcome().name())
            .param("providerReference", clip(reply.providerReference()))
            .param("attempts", reply.attempts())
            .param("took", took.toMillis())
            .param("id", operation.id())
            .update()
        == 1;
  }

  @Override
  public Optional<StoredOperation> find(Operation operation, String caller, String reference) {
    return jdbc.sql(BY_REFERENCE)
        .param("operation", operation.name())
        .param("caller", caller)
        .param("reference", reference)
        .query((row, number) -> stored(row))
        .optional();
  }

  @Override
  public Optional<StoredOperation> findByProviderReference(
      Operation operation, String provider, String providerReference) {
    return jdbc.sql(BY_PROVIDER_REFERENCE)
        .param("operation", operation.name())
        .param("provider", provider)
        .param("reference", providerReference)
        .query((row, number) -> stored(row))
        .optional();
  }

  @Override
  public List<StoredOperation> startedBefore(Instant time) {
    return jdbc.sql(RUNNING)
        .param("before", Columns.timestamp(time))
        .query((row, number) -> stored(row))
        .list();
  }

  private static @Nullable String clip(@Nullable String reference) {
    return reference == null || reference.length() <= 200 ? reference : reference.substring(0, 200);
  }

  private static StoredOperation stored(ResultSet row) throws SQLException {
    String outcome = row.getString("outcome");
    Timestamp started = row.getTimestamp("started_at");
    return new StoredOperation(
        row.getObject("operation_id", UUID.class),
        row.getObject("application_id", UUID.class),
        Operation.valueOf(row.getString("operation_name")),
        row.getString("provider_name"),
        row.getString("caller"),
        row.getString("caller_reference"),
        outcome == null ? null : Outcome.valueOf(outcome),
        row.getString("provider_reference"),
        row.getInt("attempts"),
        started.toInstant());
  }
}
