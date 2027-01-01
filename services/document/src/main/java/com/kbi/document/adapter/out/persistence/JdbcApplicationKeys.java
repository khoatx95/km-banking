package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.port.out.ApplicationKeys;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The wrapped data keys in PostgreSQL. */
public class JdbcApplicationKeys implements ApplicationKeys {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcApplicationKeys(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<String> wrapped(UUID applicationId) {
    return jdbc.sql(
            "select wrapped_key from application_key where application_id = :application and"
                + " wrapped_key is not null")
        .param("application", applicationId)
        .query(String.class)
        .optional();
  }

  @Override
  public String keep(UUID applicationId, String wrapped) {
    return jdbc.sql(
            "insert into application_key (application_id, wrapped_key) values (:application,"
                + " :wrapped) on conflict (application_id) do update set wrapped_key ="
                + " coalesce(application_key.wrapped_key, excluded.wrapped_key), updated_at ="
                + " now() returning wrapped_key")
        .param("application", applicationId)
        .param("wrapped", wrapped)
        .query(String.class)
        .single();
  }

  @Override
  public boolean closed(UUID applicationId) {
    return jdbc.sql(
                "select count(*) from application_key where application_id = :application and"
                    + " closed")
            .param("application", applicationId)
            .query(Long.class)
            .single()
        > 0;
  }

  @Override
  public void statusApplied(UUID applicationId, boolean closed, long sequence) {
    jdbc.sql(
            "insert into application_key (application_id, closed, status_sequence) values"
                + " (:application, :closed, :sequence) on conflict (application_id) do update set"
                + " closed = excluded.closed, status_sequence = excluded.status_sequence,"
                + " updated_at = now() where application_key.status_sequence <"
                + " excluded.status_sequence")
        .param("application", applicationId)
        .param("closed", closed)
        .param("sequence", sequence)
        .update();
  }
}
