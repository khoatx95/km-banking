package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.port.out.PendingDeletions;
import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The objects that an erasure left to delete. */
public class JdbcPendingDeletions implements PendingDeletions {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcPendingDeletions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<String> next(int limit) {
    return jdbc.sql(
            "select object_key from pending_deletion order by created_at, object_key limit :limit")
        .param("limit", limit)
        .query((row, number) -> Objects.requireNonNull(row.getString("object_key")))
        .list();
  }

  @Override
  public void done(String key) {
    jdbc.sql("delete from pending_deletion where object_key = :key").param("key", key).update();
  }
}
