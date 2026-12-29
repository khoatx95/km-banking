package com.kbi.identity.adapter.in.messaging;

import com.kbi.identity.application.port.in.CommandUseCase;
import com.kbi.identity.domain.RefusedException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The commands and statuses of onboarding. */
@Component
public class CommandConsumer {
  /** The command to check who the number is registered to. */
  public static final String PHONE_OWNER_REQUESTED = "onboarding.phone-owner-requested.v1";

  /** The command to disable the passkey. */
  public static final String DISABLE_REQUESTED = "onboarding.credential-disable-requested.v1";

  /** The status of an application. */
  public static final String STATUS_CHANGED = "onboarding.status-changed.v1";

  private static final Logger LOG = LoggerFactory.getLogger(CommandConsumer.class);

  private final CommandUseCase commands;
  private final Envelopes envelopes;

  /** Creates the command consumer from its collaborators. */
  public CommandConsumer(CommandUseCase commands, EventContract contract) {
    this.commands = commands;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "phone-owner", idIsGroup = false, topics = PHONE_OWNER_REQUESTED)
  void phoneOwnerRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "credential-disable", idIsGroup = false, topics = DISABLE_REQUESTED)
  void disableRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  /** Reads and applies one event of the three topics. */
  void handle(String topic, String message) {
    switch (topic) {
      case PHONE_OWNER_REQUESTED -> checkOwner(topic, message);
      case DISABLE_REQUESTED -> {
        JsonNode event = envelopes.read("CredentialDisableRequested", topic, message);
        commands.disableCredential(Envelopes.delivery(event), command(event));
      }
      default -> status(envelopes.read("StatusChanged", topic, message));
    }
  }

  private void checkOwner(String topic, String message) {
    JsonNode event = envelopes.read("PhoneOwnerRequested", topic, message);
    try {
      commands.checkPhoneOwner(Envelopes.delivery(event), command(event));
    } catch (RefusedException unavailable) {
      // A service that is down never dead-letters a command: onboarding sends it again.
      LOG.warn("a phone owner check waits for another service: {}", unavailable.refusal());
    }
  }

  private void status(JsonNode event) {
    Instant at;
    try {
      at = Instant.parse(event.get("time").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("the time of the event is not a time", impossible);
    }
    JsonNode data = event.get("data");
    commands.statusChanged(
        Envelopes.delivery(event),
        data.get("status").asString(),
        data.get("decisionMade").asBoolean(),
        at);
  }

  private static UUID command(JsonNode event) {
    return UUID.fromString(event.get("data").get("commandId").asString());
  }
}
