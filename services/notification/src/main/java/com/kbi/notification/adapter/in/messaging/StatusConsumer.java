package com.kbi.notification.adapter.in.messaging;

import com.kbi.notification.application.port.in.StatusUseCase;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The statuses that onboarding publishes. */
@Component
public class StatusConsumer {
  /** The status of an application. */
  public static final String STATUS_CHANGED = "onboarding.status-changed.v1";

  private final StatusUseCase statuses;
  private final Envelopes envelopes;

  /** Creates the consumer from its collaborators. */
  public StatusConsumer(StatusUseCase statuses, EventContract contract) {
    this.statuses = statuses;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  void handle(String topic, String message) {
    JsonNode event = envelopes.read("StatusChanged", topic, message);
    Instant at;
    try {
      at = Instant.parse(event.get("time").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("time is not a time", impossible);
    }
    JsonNode data = event.get("data");
    statuses.changed(
        Envelopes.delivery(event),
        data.get("status").asString(),
        data.get("decisionMade").asBoolean(),
        at);
  }
}
