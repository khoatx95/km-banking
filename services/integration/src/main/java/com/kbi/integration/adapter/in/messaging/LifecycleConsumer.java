package com.kbi.integration.adapter.in.messaging;

import com.kbi.integration.application.model.Delivery;
import com.kbi.integration.application.port.in.LifecycleUseCase;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Follows the status of applications, the closing of accounts and legal holds. */
@Component
public class LifecycleConsumer {
  /** The events that say how far an application is. */
  public static final String STATUS_CHANGED = "onboarding.status-changed.v1";

  /** The events that say an account is closed. */
  public static final String ACCOUNT_CLOSED = "provisioning.account-closed.v1";

  /** The events that place or lift a legal hold. */
  public static final String LEGAL_HOLD_CHANGED = "audit.legal-hold-changed.v1";

  private final LifecycleUseCase lifecycle;
  private final EventContract contract;

  /** Creates the lifecycle consumer from its collaborators. */
  public LifecycleConsumer(LifecycleUseCase lifecycle, EventContract contract) {
    this.lifecycle = lifecycle;
    this.contract = contract;
  }

  @KafkaListener(id = "status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    statusChanged(received.topic(), received.value());
  }

  void statusChanged(String topic, String message) {
    JsonNode event = read("StatusChanged", topic, message);
    lifecycle.statusChanged(
        delivery(event),
        event.get("data").get("status").asString(),
        event.get("data").get("decisionMade").asBoolean(),
        time(event.get("time").asString()));
  }

  @KafkaListener(id = "account-closed", idIsGroup = false, topics = ACCOUNT_CLOSED)
  void accountClosed(ConsumerRecord<String, String> received) {
    accountClosed(received.topic(), received.value());
  }

  void accountClosed(String topic, String message) {
    JsonNode event = read("AccountClosed", topic, message);
    LocalDate closedOn;
    try {
      closedOn = LocalDate.parse(event.get("data").get("closedOn").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("closedOn is not a date", impossible);
    }
    lifecycle.accountClosed(delivery(event), closedOn);
  }

  @KafkaListener(id = "legal-hold-changed", idIsGroup = false, topics = LEGAL_HOLD_CHANGED)
  void legalHoldChanged(ConsumerRecord<String, String> received) {
    legalHoldChanged(received.topic(), received.value());
  }

  void legalHoldChanged(String topic, String message) {
    JsonNode event = read("LegalHoldChanged", topic, message);
    lifecycle.legalHoldChanged(
        delivery(event),
        UUID.fromString(event.get("data").get("requestId").asString()),
        event.get("data").get("change").asString().equals("PLACE"));
  }

  /** The event, when it breaks no rule of its schema and names the writer of the topic. */
  private JsonNode read(String schema, String topic, String message) {
    JsonNode event = contract.read(schema, message);
    String writer = topic.substring(0, Math.max(0, topic.indexOf('.')));
    if (!event.get("source").asString().equals("/" + writer)) {
      throw new InvalidEventException("the source of the event is not the writer of the topic");
    }
    return event;
  }

  private static Delivery delivery(JsonNode event) {
    return new Delivery(
        UUID.fromString(event.get("id").asString()),
        UUID.fromString(event.get("applicationid").asString()),
        event.get("sequence").asLong());
  }

  private static Instant time(String value) {
    try {
      return OffsetDateTime.parse(value).toInstant();
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("time is not a timestamp", impossible);
    }
  }
}
