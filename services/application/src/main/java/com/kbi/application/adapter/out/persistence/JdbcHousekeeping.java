package com.kbi.application.adapter.out.persistence;

import com.kbi.application.application.port.out.MessageHousekeeping;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Deletes old bookkeeping rows. */
public class JdbcHousekeeping implements MessageHousekeeping {
  private final JdbcClient jdbc;
  private final String relaySlot;

  /** Creates the jdbc housekeeping from its collaborators. */
  public JdbcHousekeeping(JdbcClient jdbc, String relaySlot) {
    this.jdbc = jdbc;
    this.relaySlot = relaySlot;
  }

  @Override
  public void forgetProcessedBefore(Instant time) {
    jdbc.sql("delete from inbox_event where created_at < :before")
        .param("before", Columns.timestamp(time))
        .update();
  }

  @Override
  public void forgetPublishedBefore(Instant time) {
    // While the relay is behind, or its slot is missing, the rows are the only copy (SAD-003
    // Relay).
    jdbc.sql(
            "delete from outbox_event where created_at < :before and exists (select 1 from"
                + " pg_replication_slots where slot_name = :slot and confirmed_flush_lsn >="
                + " pg_current_wal_lsn() - 16777216)")
        .param("before", Columns.timestamp(time))
        .param("slot", relaySlot)
        .update();
  }

  @Override
  public void forgetKeysOfErased() {
    jdbc.sql(
            "delete from request_key where exists (select 1 from retention_state r where"
                + " r.application_id = request_key.application_id and r.erased_at is not null)")
        .update();
  }
}
