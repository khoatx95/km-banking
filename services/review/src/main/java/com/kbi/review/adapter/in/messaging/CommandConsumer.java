package com.kbi.review.adapter.in.messaging;

import com.kbi.review.application.port.in.CommandUseCase;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The commands and statuses of onboarding. */
@Component
public class CommandConsumer {
  /** The command to let people decide about an application. */
  public static final String REVIEW_REQUESTED = "onboarding.review-requested.v1";

  /** The status of an application. */
  public static final String STATUS_CHANGED = "onboarding.status-changed.v1";

  private final CommandUseCase commands;
  private final Envelopes envelopes;

  /** Creates the command consumer from its collaborators. */
  public CommandConsumer(CommandUseCase commands, EventContract contract) {
    this.commands = commands;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "review-requested", idIsGroup = false, topics = REVIEW_REQUESTED)
  void reviewRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  /** Reads and applies one event of the two topics. */
  void handle(String topic, String message) {
    if (REVIEW_REQUESTED.equals(topic)) {
      open(topic, message);
    } else {
      status(envelopes.read("StatusChanged", topic, message));
    }
  }

  private void open(String topic, String message) {
    JsonNode event = envelopes.read("ReviewRequested", topic, message);
    JsonNode data = event.get("data");
    JsonNode decision = data.path("decisionId");
    commands.openCase(
        Envelopes.delivery(event),
        UUID.fromString(data.get("commandId").asString()),
        decision.isMissingNode() || decision.isNull()
            ? null
            : UUID.fromString(decision.asString()));
  }

  private void status(JsonNode event) {
    Instant at = time(event);
    JsonNode data = event.get("data");
    commands.statusChanged(
        Envelopes.delivery(event),
        data.get("status").asString(),
        data.get("decisionMade").asBoolean(),
        at);
  }

  private static Instant time(JsonNode event) {
    try {
      return Instant.parse(event.get("time").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("the time of the event is not a time", impossible);
    }
  }
}
