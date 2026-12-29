package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.ApplicationRecords;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Locks the rows of an application before its erasure. */
public class JdbcApplicationRecords implements ApplicationRecords {
  private final JdbcClient jdbc;

  /** Creates the records from their collaborators. */
  public JdbcApplicationRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void lock(UUID applicationId) {
    jdbc.sql(
            "select application_id from device_binding where application_id = :application for"
                + " update")
        .param("application", applicationId)
        .query((row, number) -> row.getObject("application_id", UUID.class))
        .list();
  }
}
