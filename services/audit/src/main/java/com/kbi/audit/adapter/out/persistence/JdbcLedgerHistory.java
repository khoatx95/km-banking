package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.model.SearchCriteria;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.ChainedEntry;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Reads the log in PostgreSQL. */
public class JdbcLedgerHistory implements LedgerHistory {
  static final String SELECT =
      "select entry_position, event_id, source_service, source_sequence, occurred_at,"
          + " application_id, actor, action_code, outcome, reason_codes, rule_version, reference,"
          + " trace_id, previous_hash, entry_hash, created_at from audit_entry";

  private final JdbcClient jdbc;

  /** Creates the history over the service's database. */
  public JdbcLedgerHistory(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public ChainHead anchor() {
    return jdbc.sql(
            "select last_position, last_hash as entry_hash, created_at as recorded_at"
                + " from removed_period order by last_position desc limit 1")
        .query((row, number) -> JdbcLedger.chainHead(row))
        .optional()
        .orElse(ChainHead.GENESIS);
  }

  @Override
  public List<ChainedEntry> after(long position, int limit) {
    return jdbc.sql(
            SELECT + " where entry_position > :position order by entry_position limit :limit")
        .param("position", position)
        .param("limit", limit)
        .query(EntryRows::entry)
        .list();
  }

  @Override
  public Optional<ChainedEntry> at(long position) {
    return jdbc.sql(SELECT + " where entry_position = :position")
        .param("position", position)
        .query(EntryRows::entry)
        .optional();
  }

  @Override
  public List<ChainedEntry> search(SearchCriteria criteria) {
    SearchQuery query = SearchQuery.of(criteria);
    return jdbc.sql(query.sql()).params(query.values()).query(EntryRows::entry).list();
  }
}
