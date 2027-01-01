package com.kbi.integration.adapter.out.persistence;

import com.kbi.integration.application.port.out.AuditTrail;
import com.kbi.integration.application.port.out.CurrentTrace;
import com.kbi.integration.application.port.out.ResultEvents;
import com.kbi.integration.domain.AuditFact;
import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.StoredOperation;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes audit and result events into the outbox as CloudEvents; Debezium publishes them. Audit
 * events are numbered without gaps (SAD-003 Publishing).
 */
public class OutboxAuditTrail implements AuditTrail, ResultEvents {
  private static final String SERVICE = "integration";
  private static final String RECORDED = SERVICE + ".audit-recorded.v1";
  private static final String CHECKPOINTED = SERVICE + ".audit-checkpointed.v1";

  /** The key of events that concern no application. */
  private static final String NO_APPLICATION = "00000000-0000-0000-0000-000000000000";

  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final CurrentTrace trace;
  private final Clock clock;

  /** Creates the outbox audit trail from its collaborators. */
  public OutboxAuditTrail(JdbcClient jdbc, JsonMapper json, CurrentTrace trace, Clock clock) {
    this.jdbc = jdbc;
    this.json = json;
    this.trace = trace;
    this.clock = clock;
  }

  @Override
  public void write(AuditFact fact, @Nullable UUID applicationId) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("actor", fact.actor());
    data.put("action", fact.action());
    data.put("outcome", fact.outcome());
    data.put("reasonCodes", fact.reasonCodes());
    put(data, "reference", fact.reference());
    long sequence =
        jdbc.sql(
                "update audit_sequence set last_sequence = last_sequence + 1, updated_at = now()"
                    + " where sequence_id = 1 returning last_sequence")
            .query(Long.class)
            .single();
    insert(RECORDED, "audit-recorded", applicationId, sequence, data);
  }

  @Override
  public void checkpoint() {
    // The lock waits for transactions that hold a number and have not committed.
    long highest =
        jdbc.sql("select last_sequence from audit_sequence where sequence_id = 1 for update")
            .query(Long.class)
            .single();
    insert(
        CHECKPOINTED,
        "audit-checkpointed",
        null,
        Math.max(1, highest),
        Map.of("highestSequence", highest));
  }

  @Override
  public void completed(StoredOperation operation, Outcome outcome) {
    long sequence = jdbc.sql("select nextval('result_event_sequence')").query(Long.class).single();
    String capability = operation.operation().adapter().id();
    insert(
        SERVICE + "." + capability + "-completed.v1",
        capability + "-completed",
        operation.applicationId(),
        sequence,
        Map.of(
            "operationId", operation.id().toString(),
            "outcome", outcome.name(),
            "reasonCodes", List.of()));
  }

  private void insert(
      String topic,
      String name,
      @Nullable UUID applicationId,
      long sequence,
      Map<String, Object> data) {
    UUID id = UUID.randomUUID();
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("specversion", "1.0");
    event.put("id", id.toString());
    event.put("source", "/" + SERVICE);
    event.put("type", "com.kbi." + SERVICE + "." + name + ".v1");
    event.put("time", clock.instant().truncatedTo(ChronoUnit.MICROS).toString());
    event.put("datacontenttype", "application/json");
    put(event, "applicationid", applicationId == null ? null : applicationId.toString());
    event.put("sequence", sequence);
    put(event, "traceparent", traceparent());
    event.put("data", data);
    jdbc.sql(
            "insert into outbox_event (id, topic, message_key, payload, sequence_number) values"
                + " (:id, :topic, :key, :payload, :sequence)")
        .param("id", id)
        .param("topic", topic)
        .param("key", applicationId == null ? NO_APPLICATION : applicationId.toString())
        .param("payload", json.writeValueAsString(event))
        .param("sequence", sequence)
        .update();
  }

  private @Nullable String traceparent() {
    String id = trace.id();
    // A random span part: the consumer continues the trace, not a particular span.
    return id == null || id.length() != 32
        ? null
        : "00-" + id + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + "-01";
  }

  private static void put(Map<String, Object> target, String name, @Nullable Object value) {
    if (value != null) {
      target.put(name, value);
    }
  }
}
