package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.port.out.HoldEventPublisher;
import com.kbi.audit.domain.LegalHoldRequest;
import com.kbi.audit.domain.Signoff;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Writes the change of a hold into the outbox as a CloudEvent; Debezium publishes it. */
public class OutboxHoldEvents implements HoldEventPublisher {
  static final String TOPIC = "audit.legal-hold-changed.v1";

  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final com.kbi.audit.application.port.out.CurrentTrace trace;

  /** Creates the outbox hold events from its collaborators. */
  public OutboxHoldEvents(
      JdbcClient jdbc, JsonMapper json, com.kbi.audit.application.port.out.CurrentTrace trace) {
    this.jdbc = jdbc;
    this.json = json;
    this.trace = trace;
  }

  @Override
  public void changed(LegalHoldRequest request) {
    Signoff confirmed = Objects.requireNonNull(request.confirmed(), "confirmed");
    String key = request.applicationId().toString();
    long sequence = next(key);
    UUID id = UUID.randomUUID();
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("specversion", "1.0");
    event.put("id", id.toString());
    event.put("source", "/audit");
    event.put("type", "com.kbi.audit.legal-hold-changed.v1");
    event.put("time", confirmed.at().toString());
    event.put("datacontenttype", "application/json");
    event.put("applicationid", key);
    event.put("sequence", sequence);
    put(event, "traceparent", traceparent());
    event.put(
        "data",
        Map.of(
            "requestId", request.id().toString(),
            "change", request.terms().change().name(),
            "changedAt", confirmed.at().toString()));
    jdbc.sql(
            "insert into outbox_event (id, topic, message_key, payload, sequence_number) values"
                + " (:id, :topic, :key, :payload, :sequence)")
        .param("id", id)
        .param("topic", TOPIC)
        .param("key", key)
        .param("payload", json.writeValueAsString(event))
        .param("sequence", sequence)
        .update();
  }

  private long next(String key) {
    return jdbc.sql(
            "insert into event_sequence (topic, message_key, last_sequence) values (:topic, :key,"
                + " 1) on conflict (topic, message_key) do update set last_sequence ="
                + " event_sequence.last_sequence + 1, updated_at = now() returning last_sequence")
        .param("topic", TOPIC)
        .param("key", key)
        .query(Long.class)
        .single();
  }

  private @Nullable String traceparent() {
    String id = trace.id();
    // A random span part: the consumer continues the trace, not a particular span.
    return id == null || id.length() != 32
        ? null
        : "00-" + id + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + "-01";
  }

  private static void put(Map<String, Object> event, String name, @Nullable Object value) {
    if (value != null) {
      event.put(name, value);
    }
  }
}
