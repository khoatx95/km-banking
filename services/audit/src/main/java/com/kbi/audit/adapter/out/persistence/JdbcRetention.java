package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.port.out.RetentionRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Record periods, holds and erasure confirmations. */
public class JdbcRetention implements RetentionRepository {
  private final JdbcClient jdbc;

  /** Creates the jdbc retention from its collaborators. */
  public JdbcRetention(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void ends(UUID applicationId, Instant at) {
    jdbc.sql(
            "insert into retention_state (application_id, ends_at) values (:id, :at) on conflict"
                + " (application_id) do update set ends_at = excluded.ends_at, updated_at = now()")
        .param("id", applicationId)
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void held(UUID applicationId, boolean held) {
    jdbc.sql(
            "insert into retention_state (application_id, legal_hold) values (:id, :held) on"
                + " conflict (application_id) do update set legal_hold = excluded.legal_hold,"
                + " updated_at = now()")
        .param("id", applicationId)
        .param("held", held)
        .update();
  }

  @Override
  public void erasedBy(UUID applicationId, String service) {
    jdbc.sql(
            "insert into erasure_confirmation (application_id, service) values (:id, :service)"
                + " on conflict do nothing")
        .param("id", applicationId)
        .param("service", service)
        .update();
  }

  @Override
  public Map<UUID, Instant> due(Instant now) {
    Map<UUID, Instant> due = new LinkedHashMap<>();
    jdbc.sql(
            "select application_id, ends_at from retention_state where ends_at <= :now and not"
                + " legal_hold and erasure_completed_at is null order by ends_at limit 500")
        .param("now", Columns.timestamp(now))
        .query(row -> {
          due.put(row.getObject("application_id", UUID.class), Columns.instant(row, "ends_at"));
        });
    return due;
  }

  @Override
  public Set<String> erasers(UUID applicationId) {
    return jdbc
        .sql(
            "select service from erasure_confirmation where application_id = :id order by service"
                + " limit 100")
        .param("id", applicationId)
        .query(String.class)
        .list()
        .stream()
        .collect(Collectors.toUnmodifiableSet());
  }

  @Override
  public void completed(UUID applicationId, Instant at) {
    jdbc.sql(
            "update retention_state set erasure_completed_at = :at, updated_at = :at"
                + " where application_id = :id")
        .param("id", applicationId)
        .param("at", Columns.timestamp(at))
        .update();
  }
}
