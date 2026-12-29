package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.ChainedEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The log in PostgreSQL. Appending also moves the head, in the caller's transaction. */
public class JdbcLedger implements LedgerRepository {
  private static final String INSERT_ENTRY =
      "insert into audit_entry (entry_position, event_id, source_service, source_sequence,"
          + " occurred_at, application_id, actor, action_code, outcome, reason_codes, rule_version,"
          + " reference, trace_id, previous_hash, entry_hash, created_at, updated_at) values"
          + " (:position, :eventId, :source, :sequence, :occurredAt, :applicationId, :actor,"
          + " :action, :outcome, :reasons, :ruleVersion, :reference, :traceId, :previousHash,"
          + " :hash, :recordedAt, :recordedAt)";

  private final JdbcClient jdbc;

  /** Creates the jdbc ledger from its collaborators. */
  public JdbcLedger(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<AuditEvent> claim(List<AuditEvent> events) {
    return events.stream()
        .filter(event ->
            jdbc.sql(
                        "insert into inbox_event (event_id) values (:id)"
                            + " on conflict (event_id) do nothing")
                    .param("id", event.eventId())
                    .update()
                == 1)
        .toList();
  }

  @Override
  public ChainHead lockHead() {
    return head(
        "select last_position, entry_hash, recorded_at from chain_head where chain_id = 1 for"
            + " update");
  }

  @Override
  public ChainHead head() {
    return head("select last_position, entry_hash, recorded_at from chain_head where chain_id = 1");
  }

  private ChainHead head(String sql) {
    return jdbc.sql(sql).query((row, number) -> chainHead(row)).single();
  }

  @Override
  public void append(List<ChainedEntry> entries) {
    entries.forEach(entry -> jdbc.sql(INSERT_ENTRY).params(values(entry)).update());
    ChainedEntry last = entries.getLast();
    jdbc.sql(
            "update chain_head set last_position = :position, entry_hash = :hash,"
                + " recorded_at = :recordedAt, updated_at = :recordedAt where chain_id = 1")
        .param("position", last.position())
        .param("hash", last.hash())
        .param("recordedAt", Columns.timestamp(last.recordedAt()))
        .update();
  }

  @Override
  public long nextOwnSequence() {
    return jdbc.sql(
            "update audit_sequence set last_sequence = last_sequence + 1, updated_at = now()"
                + " where sequence_id = 1 returning last_sequence")
        .query(Long.class)
        .single();
  }

  static ChainHead chainHead(java.sql.ResultSet row) throws java.sql.SQLException {
    return new ChainHead(
        row.getLong("last_position"),
        Columns.text(row, "entry_hash"),
        Columns.instant(row, "recorded_at"));
  }

  private static Map<String, Object> values(ChainedEntry entry) {
    AuditEvent event = entry.event();
    AuditFact fact = event.fact();
    Map<String, Object> values = new HashMap<>();
    values.put("position", entry.position());
    values.put("eventId", event.eventId());
    values.put("source", event.origin().service());
    values.put("sequence", event.origin().sequence());
    values.put("occurredAt", Columns.timestamp(event.occurredAt()));
    values.put("applicationId", event.applicationId());
    values.put("actor", fact.actor());
    values.put("action", fact.action());
    values.put("outcome", fact.outcome());
    values.put("reasons", String.join(",", new ArrayList<>(fact.reasonCodes())));
    values.put("ruleVersion", fact.ruleVersion());
    values.put("reference", fact.reference());
    values.put("traceId", event.traceId());
    values.put("previousHash", entry.previousHash());
    values.put("hash", entry.hash());
    values.put("recordedAt", Columns.timestamp(entry.recordedAt()));
    return values;
  }
}
