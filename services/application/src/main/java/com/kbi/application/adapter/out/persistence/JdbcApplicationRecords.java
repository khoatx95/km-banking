package com.kbi.application.adapter.out.persistence;

import com.kbi.application.application.port.out.ApplicationRecords;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** One row for each application, locked while it changes. */
public class JdbcApplicationRecords implements ApplicationRecords {
  private final JdbcClient jdbc;

  /** Creates the jdbc application records from its collaborators. */
  public JdbcApplicationRecords(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean lock(UUID applicationId) {
    jdbc.sql(
            "insert into application_record (application_id) values (:id)"
                + " on conflict (application_id) do nothing")
        .param("id", applicationId)
        .update();
    jdbc.sql("select application_id from application_record where application_id = :id for update")
        .param("id", applicationId)
        .query()
        .singleRow();
    return erased(applicationId);
  }

  @Override
  public boolean erased(UUID applicationId) {
    return jdbc.sql(
            "select exists (select 1 from retention_state where application_id = :id"
                + " and erased_at is not null)")
        .param("id", applicationId)
        .query(Boolean.class)
        .single();
  }
}
