package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.port.out.ApplicationRecords;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Locks the row of an application before its records are erased. */
public class JdbcApplicationRecords implements ApplicationRecords {
  private final JdbcClient jdbc;

  /** Creates the jdbc application records from its collaborators. */
  public JdbcApplicationRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void lock(UUID applicationId) {
    jdbc.sql(
            "select application_id from application_workflow where application_id = :id for"
                + " update")
        .param("id", applicationId)
        .query((row, number) -> row.getObject(1, UUID.class))
        .optional();
  }
}
