package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.port.out.ApplicationRecords;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Locks what an erasure removes. */
public class JdbcApplicationRecords implements ApplicationRecords {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcApplicationRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void lock(UUID applicationId) {
    jdbc.sql(
            "select application_id from application_key where application_id = :application for"
                + " update")
        .param("application", applicationId)
        .query((row, number) -> row.getObject("application_id", UUID.class))
        .list();
  }
}
