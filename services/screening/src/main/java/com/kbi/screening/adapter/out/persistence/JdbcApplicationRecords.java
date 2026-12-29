package com.kbi.screening.adapter.out.persistence;

import com.kbi.screening.application.port.out.ApplicationRecords;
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
            "select application_id from identity_hash where application_id = :application for"
                + " update")
        .param("application", applicationId)
        .query((row, number) -> row.getObject("application_id", UUID.class))
        .list();
  }
}
