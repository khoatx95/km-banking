package com.kbi.notification.adapter.out.persistence;

import com.kbi.notification.application.port.out.Inbox;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Processed event IDs in PostgreSQL. */
public class JdbcInbox implements Inbox {
  private final JdbcClient jdbc;

  /** Creates the jdbc inbox from its collaborators. */
  public JdbcInbox(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean firstTime(UUID eventId) {
    return jdbc.sql(
                "insert into inbox_event (event_id) values (:id) on conflict (event_id) do nothing")
            .param("id", eventId)
            .update()
        == 1;
  }
}
