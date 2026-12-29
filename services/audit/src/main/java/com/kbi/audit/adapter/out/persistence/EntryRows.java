package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.ChainedEntry;
import com.kbi.audit.domain.Origin;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/** Reads a row of the log back into the entry that was hashed. */
final class EntryRows {
  private EntryRows() {}

  static ChainedEntry entry(ResultSet row, int number) throws SQLException {
    String reasons = Columns.text(row, "reason_codes");
    AuditFact fact =
        new AuditFact(
            Columns.text(row, "actor"),
            Columns.text(row, "action_code"),
            Columns.text(row, "outcome"),
            reasons.isEmpty() ? List.of() : List.of(reasons.split(",", -1)),
            row.getString("rule_version"),
            row.getString("reference"));
    AuditEvent event =
        new AuditEvent(
            row.getObject("event_id", UUID.class),
            new Origin(Columns.text(row, "source_service"), row.getLong("source_sequence")),
            Columns.instant(row, "occurred_at"),
            row.getObject("application_id", UUID.class),
            row.getString("trace_id"),
            fact);
    return new ChainedEntry(
        row.getLong("entry_position"),
        event,
        Columns.instant(row, "created_at"),
        Columns.text(row, "previous_hash"),
        Columns.text(row, "entry_hash"));
  }
}
