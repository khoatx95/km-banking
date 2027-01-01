package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.port.out.Signings;
import com.kbi.document.domain.Signing;
import com.kbi.document.domain.SigningState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The signings in PostgreSQL. */
public class JdbcSignings implements Signings {
  private static final String SELECT =
      "select application_id, command_id, terms_version, terms_digest, signing_state,"
          + " operation_id, provider_reference from signing";

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcSignings(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Signing> answering(UUID applicationId, UUID commandId) {
    return jdbc.sql(SELECT + " where application_id = :application and command_id = :command")
        .param("application", applicationId)
        .param("command", commandId)
        .query((row, number) -> signing(row))
        .optional();
  }

  @Override
  public Optional<Signing> startedBy(UUID operationId) {
    return jdbc.sql(SELECT + " where operation_id = :operation for update")
        .param("operation", operationId)
        .query((row, number) -> signing(row))
        .optional();
  }

  @Override
  public void add(Signing signing) {
    jdbc.sql(
            "insert into signing (application_id, command_id, terms_version, terms_digest,"
                + " signing_state, operation_id, provider_reference) values (:application,"
                + " :command, :version, :digest, :state, :operation, :reference) on conflict"
                + " (application_id, command_id) do nothing")
        .param("application", signing.applicationId())
        .param("command", signing.commandId())
        .param("version", signing.termsVersion())
        .param("digest", signing.termsDigest())
        .param("state", signing.state().name())
        .param("operation", signing.operationId())
        .param("reference", signing.providerReference())
        .update();
  }

  @Override
  public void update(Signing signing) {
    jdbc.sql(
            "update signing set signing_state = :state, updated_at = now() where application_id ="
                + " :application and command_id = :command")
        .param("state", signing.state().name())
        .param("application", signing.applicationId())
        .param("command", signing.commandId())
        .update();
  }

  @Override
  public List<Signing> confirmed(int limit) {
    return jdbc.sql(SELECT + " where signing_state = 'CONFIRMED' order by updated_at limit :limit")
        .param("limit", limit)
        .query((row, number) -> signing(row))
        .list();
  }

  @Override
  public void voidAll(UUID applicationId) {
    jdbc.sql(
            "update signing set signing_state = 'VOIDED', updated_at = now() where application_id ="
                + " :application and signing_state <> 'VOIDED'")
        .param("application", applicationId)
        .update();
  }

  private static Signing signing(ResultSet row) throws SQLException {
    return new Signing(
        row.getObject("application_id", UUID.class),
        row.getObject("command_id", UUID.class),
        row.getString("terms_version"),
        row.getString("terms_digest"),
        SigningState.valueOf(row.getString("signing_state")),
        row.getObject("operation_id", UUID.class),
        row.getString("provider_reference"));
  }
}
