package com.kbi.provisioning.adapter.in.messaging;

import com.kbi.provisioning.application.model.Delivery;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Reads the envelope of a checked event. */
final class Envelopes {
  private final EventContract contract;

  Envelopes(EventContract contract) {
    this.contract = contract;
  }

  /** The event, when it breaks no rule of its schema and names the writer of the topic. */
  JsonNode read(String schema, String topic, String message) {
    JsonNode event = contract.read(schema, message);
    String writer = topic.substring(0, Math.max(0, topic.indexOf('.')));
    if (!event.get("source").asString().equals("/" + writer)) {
      throw new InvalidEventException("the source of the event is not the writer of the topic");
    }
    return event;
  }

  static Delivery delivery(JsonNode event) {
    return new Delivery(
        UUID.fromString(event.get("id").asString()),
        UUID.fromString(event.get("applicationid").asString()),
        event.get("sequence").asLong());
  }
}
