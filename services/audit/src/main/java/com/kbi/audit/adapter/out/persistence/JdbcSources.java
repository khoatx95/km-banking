package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.port.out.SourceRepository;
import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.SourceProgress;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The progress of each service's audit sequence. */
public class JdbcSources implements SourceRepository {
  private static final String SELECT =
      "select source_service, complete_sequence, highest_sequence, reported_at, missing_since"
          + " from source_state";

  private final JdbcClient jdbc;

  /** Creates the jdbc sources from its collaborators. */
  public JdbcSources(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void received(List<AuditEvent> events) {
    events.stream()
        .collect(Collectors.groupingBy(event -> event.origin().service()))
        .forEach(this::received);
  }

  private void received(String service, List<AuditEvent> events) {
    SourceProgress before = locked(service);
    long newest = 0;
    for (AuditEvent event : events) {
      long sequence = event.origin().sequence();
      newest = Math.max(newest, sequence);
      if (sequence > before.complete()) {
        jdbc.sql(
                "insert into pending_sequence (source_service, source_sequence) values (:source,"
                    + " :sequence) on conflict do nothing")
            .param("source", service)
            .param("sequence", sequence)
            .update();
      }
    }
    Set<Long> waiting =
        new HashSet<>(
            jdbc.sql(
                    "select source_sequence from pending_sequence where source_service = :source"
                        + " order by source_sequence limit 10000")
                .param("source", service)
                .query(Long.class)
                .list());
    SourceProgress after = before.received(newest, waiting);
    jdbc.sql(
            "delete from pending_sequence where source_service = :source and source_sequence <="
                + " :reached")
        .param("source", service)
        .param("reached", after.complete())
        .update();
    save(after);
  }

  @Override
  public void checkpoint(String service, long committed) {
    save(locked(service).checkpoint(committed, java.time.Instant.now()));
  }

  @Override
  public Map<String, SourceProgress> progress() {
    return jdbc
        .sql(SELECT + " order by source_service limit 100")
        .query((row, number) -> read(row))
        .list()
        .stream()
        .collect(Collectors.toMap(SourceProgress::service, Function.identity()));
  }

  @Override
  public void observed(SourceProgress progress) {
    save(progress);
  }

  private SourceProgress locked(String service) {
    jdbc.sql("insert into source_state (source_service) values (:source) on conflict do nothing")
        .param("source", service)
        .update();
    return jdbc.sql(SELECT + " where source_service = :source for update")
        .param("source", service)
        .query((row, number) -> read(row))
        .single();
  }

  private void save(SourceProgress progress) {
    jdbc.sql(
            "insert into source_state (source_service, complete_sequence, highest_sequence,"
                + " reported_at, missing_since) values (:source, :complete, :highest,"
                + " :checkpointAt, :missingSince) on conflict (source_service) do update set"
                + " complete_sequence = excluded.complete_sequence, highest_sequence ="
                + " excluded.highest_sequence, reported_at = excluded.reported_at, missing_since ="
                + " excluded.missing_since, updated_at = now()")
        .param("source", progress.service())
        .param("complete", progress.complete())
        .param("highest", progress.highest())
        .param(
            "checkpointAt",
            progress.checkpointAt() == null ? null : Columns.timestamp(progress.checkpointAt()))
        .param(
            "missingSince",
            progress.missingSince() == null ? null : Columns.timestamp(progress.missingSince()))
        .update();
  }

  private static SourceProgress read(java.sql.ResultSet row) throws java.sql.SQLException {
    return new SourceProgress(
        Columns.text(row, "source_service"),
        row.getLong("complete_sequence"),
        row.getLong("highest_sequence"),
        Columns.optionalInstant(row, "reported_at"),
        Columns.optionalInstant(row, "missing_since"));
  }
}
