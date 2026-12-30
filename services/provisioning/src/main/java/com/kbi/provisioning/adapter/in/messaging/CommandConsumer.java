package com.kbi.provisioning.adapter.in.messaging;

import com.kbi.provisioning.application.port.in.ClosureUseCase;
import com.kbi.provisioning.application.port.in.LifecycleUseCase;
import com.kbi.provisioning.application.port.in.ProvisionUseCase;
import com.kbi.provisioning.domain.Command;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The commands and statuses of onboarding. */
@Component
public class CommandConsumer {
  /** The command to open the account. */
  public static final String PROVISIONING_REQUESTED = "onboarding.provisioning-requested.v1";

  /** The command to close the records. */
  public static final String CLOSURE_REQUESTED = "onboarding.closure-requested.v1";

  /** The status of an application. */
  public static final String STATUS_CHANGED = "onboarding.status-changed.v1";

  private final ProvisionUseCase provisioning;
  private final ClosureUseCase closure;
  private final LifecycleUseCase lifecycle;
  private final Envelopes envelopes;

  /** Creates the command consumer from its collaborators. */
  public CommandConsumer(
      ProvisionUseCase provisioning,
      ClosureUseCase closure,
      LifecycleUseCase lifecycle,
      EventContract contract) {
    this.provisioning = provisioning;
    this.closure = closure;
    this.lifecycle = lifecycle;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "provisioning-requested", idIsGroup = false, topics = PROVISIONING_REQUESTED)
  void provisioningRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "closure-requested", idIsGroup = false, topics = CLOSURE_REQUESTED)
  void closureRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  /** Reads and applies one event of the three topics. */
  void handle(String topic, String message) {
    switch (topic) {
      case PROVISIONING_REQUESTED -> provision(topic, message);
      case CLOSURE_REQUESTED -> {
        JsonNode event = envelopes.read("ClosureRequested", topic, message);
        closure.close(Envelopes.delivery(event), command(event));
      }
      default -> status(envelopes.read("StatusChanged", topic, message));
    }
  }

  private void provision(String topic, String message) {
    JsonNode event = envelopes.read("ProvisioningRequested", topic, message);
    JsonNode data = event.get("data");
    String decision = optional(data, "decisionId");
    String screened = optional(data, "screenedAt");
    provisioning.provision(
        Envelopes.delivery(event),
        new Command(
            command(event),
            decision == null ? null : UUID.fromString(decision),
            optional(data, "termsDigest"),
            screened == null ? null : time(screened)));
  }

  private void status(JsonNode event) {
    Instant at = time(event.get("time").asString());
    JsonNode data = event.get("data");
    lifecycle.statusChanged(
        Envelopes.delivery(event),
        data.get("status").asString(),
        data.get("decisionMade").asBoolean(),
        at);
  }

  private static UUID command(JsonNode event) {
    return UUID.fromString(event.get("data").get("commandId").asString());
  }

  private static @Nullable String optional(JsonNode data, String field) {
    JsonNode value = data.path(field);
    return value.isMissingNode() || value.isNull() ? null : value.asString();
  }

  static Instant time(String value) {
    try {
      return Instant.parse(value);
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("a time of the event is not a time", impossible);
    }
  }
}
