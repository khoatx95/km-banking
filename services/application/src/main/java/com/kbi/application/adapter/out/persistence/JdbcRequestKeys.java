package com.kbi.application.adapter.out.persistence;

import com.kbi.application.application.model.EarlierRequest;
import com.kbi.application.application.port.out.RequestKeys;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Idempotency keys in PostgreSQL. */
public class JdbcRequestKeys implements RequestKeys {
  private final JdbcClient jdbc;

  /** Creates the jdbc request keys from its collaborators. */
  public JdbcRequestKeys(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<EarlierRequest> find(UUID applicationId, String key) {
    return jdbc.sql(
            "select fingerprint, result_reference from request_key where application_id ="
                + " :application and idempotency_key = :key")
        .param("application", applicationId)
        .param("key", key)
        .query((row, number) -> new EarlierRequest(row.getString(1), row.getString(2)))
        .optional();
  }

  @Override
  public void keep(UUID applicationId, String key, EarlierRequest request) {
    jdbc.sql(
            "insert into request_key (application_id, idempotency_key, fingerprint,"
                + " result_reference) values (:application, :key, :fingerprint, :result)")
        .param("application", applicationId)
        .param("key", key)
        .param("fingerprint", request.fingerprint())
        .param("result", request.result())
        .update();
  }
}
