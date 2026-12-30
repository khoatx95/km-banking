package com.kbi.provisioning.adapter.out.persistence;

import com.kbi.provisioning.application.port.out.CurrentTrace;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Writes CloudEvents into the outbox of the current transaction; Debezium publishes them. */
public class Outbox {
  private static final String SERVICE = "provisioning";

  /** The key of events that concern no application. */
  private static final String NO_APPLICATION = "00000000-0000-0000-0000-000000000000";

  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final CurrentTrace trace;
  private final Clock clock;

  /** Creates the outbox from its collaborators. */
  public Outbox(JdbcClient jdbc, JsonMapper json, CurrentTrace trace, Clock clock) {
    this.jdbc = jdbc;
    this.json = json;
    this.trace = trace;
    this.clock = clock;
  }

  /** Writes the event {@code name}, such as {@code status-changed}, of version 1. */
  void write(String name, @Nullable UUID applicationId, long sequence, Map<String, Object> data) {
    String topic = SERVICE + "." + name + ".v1";
    UUID id = UUID.randomUUID();
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("specversion", "1.0");
    event.put("id", id.toString());
    event.put("source", "/" + SERVICE);
    event.put("type", "com.kbi." + topic);
    event.put("time", clock.instant().truncatedTo(ChronoUnit.MICROS).toString());
    event.put("datacontenttype", "application/json");
    if (applicationId != null) {
      event.put("applicationid", applicationId.toString());
    }
    event.put("sequence", sequence);
    String traceparent = traceparent();
    if (traceparent != null) {
      event.put("traceparent", traceparent);
    }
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
}
