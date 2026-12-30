package com.kbi.notification.adapter.out.persistence;

import com.kbi.notification.application.port.out.AuditTrail;
import com.kbi.notification.domain.AuditFact;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Audit events, numbered without gaps, written into the outbox (SAD-003 Publishing). */
public class OutboxAuditTrail implements AuditTrail {
  private final JdbcClient jdbc;
  private final Outbox outbox;

  /** Creates the outbox audit trail from its collaborators. */
  public OutboxAuditTrail(JdbcClient jdbc, Outbox outbox) {
    this.jdbc = jdbc;
    this.outbox = outbox;
  }

  @Override
  public void write(AuditFact fact, @Nullable UUID applicationId) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("actor", fact.actor());
    data.put("action", fact.action());
    data.put("outcome", fact.outcome());
    data.put("reasonCodes", fact.reasonCodes());
    String reference = fact.reference();
    if (reference != null) {
      data.put("reference", reference);
    }
    long sequence =
        jdbc.sql(
                "update audit_sequence set last_sequence = last_sequence + 1, updated_at = now()"
                    + " where sequence_id = 1 returning last_sequence")
            .query(Long.class)
            .single();
    outbox.write("audit-recorded", applicationId, sequence, data);
  }

  @Override
  public void checkpoint() {
    // The lock waits for transactions that hold a number and have not committed.
    long highest =
        jdbc.sql("select last_sequence from audit_sequence where sequence_id = 1 for update")
            .query(Long.class)
            .single();
    outbox.write(
        "audit-checkpointed", null, Math.max(1, highest), Map.of("highestSequence", highest));
  }
}
