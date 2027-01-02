package com.kbi.ekyc.adapter.in.messaging;

import com.kbi.ekyc.application.port.in.RecoveryCheckUseCase;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The commands and statuses of the recoveries of identity. */
@Component
public class RecoveryConsumer {
  /** The command to check the captures of a recovery. */
  public static final String CHECK_REQUESTED = "identity.recovery-check-requested.v1";

  /** The status of a recovery. */
  public static final String STATUS_CHANGED = "identity.recovery-status-changed.v1";

  private final RecoveryCheckUseCase recoveries;
  private final Envelopes envelopes;

  /** Creates the consumer from its collaborators. */
  public RecoveryConsumer(RecoveryCheckUseCase recoveries, EventContract contract) {
    this.recoveries = recoveries;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "recovery-check-requested", idIsGroup = false, topics = CHECK_REQUESTED)
  void checkRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "recovery-status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  /** Reads and applies one event of the two topics. */
  void handle(String topic, String message) {
    if (CHECK_REQUESTED.equals(topic)) {
      JsonNode event = envelopes.read("RecoveryCheckRequested", topic, message);
      JsonNode data = event.get("data");
      recoveries.check(
          Envelopes.delivery(event), id(data, "recoveryId"), id(data, "commandId"), time(event));
    } else {
      JsonNode event = envelopes.read("RecoveryStatusChanged", topic, message);
      JsonNode data = event.get("data");
      recoveries.changed(
          Envelopes.delivery(event),
          id(data, "recoveryId"),
          data.get("status").asString(),
          time(event));
    }
  }

  private static UUID id(JsonNode data, String field) {
    return UUID.fromString(data.get(field).asString());
  }

  private static Instant time(JsonNode event) {
    try {
      return Instant.parse(event.get("time").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("the time of the event is not a time", impossible);
    }
  }
}
