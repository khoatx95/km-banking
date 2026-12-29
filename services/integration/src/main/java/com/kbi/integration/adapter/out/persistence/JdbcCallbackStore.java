package com.kbi.integration.adapter.out.persistence;

import com.kbi.integration.application.port.out.CallbackStore;
import com.kbi.integration.domain.Outcome;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The accepted callbacks in PostgreSQL. */
public class JdbcCallbackStore implements CallbackStore {
  private final JdbcClient jdbc;

  /** Creates the callback store from its collaborators. */
  public JdbcCallbackStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(String provider, String callbackId, UUID operationId, Outcome outcome) {
    return jdbc.sql(
                "insert into provider_callback (provider_name, callback_id, operation_id, outcome)"
                    + " values (:provider, :callback, :operation, :outcome) on conflict do nothing")
            .param("provider", provider)
            .param("callback", callbackId)
            .param("operation", operationId)
            .param("outcome", outcome.name())
            .update()
        == 1;
  }
}
