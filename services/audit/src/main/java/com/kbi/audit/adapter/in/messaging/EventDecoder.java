package com.kbi.audit.adapter.in.messaging;

import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.Origin;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** Turns a valid event into what the use cases take. The topic names the writing service. */
public class EventDecoder {
  private final EventContract contract;

  /** Creates the event decoder from its collaborators. */
  public EventDecoder(EventContract contract) {
    this.contract = contract;
  }

  AuditEvent auditRecorded(String topic, String payload) {
    JsonNode event = contract.read("AuditRecorded", payload);
    String service = writer(topic, event);
    JsonNode data = event.get("data");
    List<String> reasons = new ArrayList<>();
    data.get("reasonCodes").forEach(reason -> reasons.add(reason.asString()));
    String traceparent = optional(event, "traceparent");
    return new AuditEvent(
        UUID.fromString(event.get("id").asString()),
        new Origin(service, event.get("sequence").asLong()),
        time(event),
        applicationId(event),
        traceparent == null ? null : traceparent.substring(3, 35),
        new AuditFact(
            data.get("actor").asString(),
            data.get("action").asString(),
            data.get("outcome").asString(),
            reasons,
            optional(data, "ruleVersion"),
            optional(data, "reference")));
  }

  Checkpoint checkpoint(String topic, String payload) {
    JsonNode event = contract.read("AuditCheckpointed", payload);
    return new Checkpoint(writer(topic, event), event.get("data").get("highestSequence").asLong());
  }

  StatusChange statusChanged(String topic, String payload) {
    JsonNode event = contract.read("StatusChanged", payload);
    writer(topic, event);
    return new StatusChange(
        UUID.fromString(event.get("applicationid").asString()),
        event.get("data").get("status").asString(),
        event.get("data").get("decisionMade").asBoolean(),
        time(event));
  }

  AccountClosure accountClosed(String topic, String payload) {
    JsonNode event = contract.read("AccountClosed", payload);
    writer(topic, event);
    try {
      return new AccountClosure(
          UUID.fromString(event.get("applicationid").asString()),
          LocalDate.parse(event.get("data").get("closedOn").asString()));
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("closedOn is not a date", impossible);
    }
  }

  /** The service of the topic; an event that names another service as its source is refused. */
  private static String writer(String topic, JsonNode event) {
    String service = topic.substring(0, Math.max(0, topic.indexOf('.')));
    if (!event.get("source").asString().equals("/" + service)) {
      throw new InvalidEventException("the source of the event is not the writer of the topic");
    }
    return service;
  }

  private static Instant time(JsonNode event) {
    try {
      return OffsetDateTime.parse(event.get("time").asString()).toInstant();
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("time is not a timestamp", impossible);
    }
  }

  private static @Nullable UUID applicationId(JsonNode event) {
    String id = optional(event, "applicationid");
    return id == null ? null : UUID.fromString(id);
  }

  private static @Nullable String optional(JsonNode node, String name) {
    JsonNode value = node.get(name);
    return value == null ? null : value.asString();
  }

  /** A service's highest committed audit number. */
  record Checkpoint(String service, long committed) {}

  /** A status of an application, and whether a decision had been made. */
  record StatusChange(UUID applicationId, String status, boolean decided, Instant at) {}

  /** The closing of an application's account. */
  record AccountClosure(UUID applicationId, LocalDate closedOn) {}
}
