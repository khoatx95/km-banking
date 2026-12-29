package com.kbi.document.adapter.in.messaging;

import com.kbi.document.application.port.in.LifecycleUseCase;
import com.kbi.document.application.port.in.SigningUseCase;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The commands and statuses of onboarding and the signing results of integration. */
@Component
public class CommandConsumer {
  /** The command to have the terms signed. */
  public static final String SIGNING_REQUESTED = "onboarding.signing-requested.v1";

  /** The command to mark the signed terms as void. */
  public static final String TERMS_VOID_REQUESTED = "onboarding.terms-void-requested.v1";

  /** The answer of the e-signature provider. */
  public static final String SIGNING_COMPLETED = "integration.e-signature-completed.v1";

  /** The status of an application. */
  public static final String STATUS_CHANGED = "onboarding.status-changed.v1";

  private final SigningUseCase signings;
  private final LifecycleUseCase lifecycle;
  private final Envelopes envelopes;

  /** Creates the command consumer from its collaborators. */
  public CommandConsumer(
      SigningUseCase signings, LifecycleUseCase lifecycle, EventContract contract) {
    this.signings = signings;
    this.lifecycle = lifecycle;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "signing-requested", idIsGroup = false, topics = SIGNING_REQUESTED)
  void signingRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "terms-void-requested", idIsGroup = false, topics = TERMS_VOID_REQUESTED)
  void termsVoidRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "signing-completed", idIsGroup = false, topics = SIGNING_COMPLETED)
  void signingCompleted(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  /** Reads and applies one event of the four topics. */
  void handle(String topic, String message) {
    switch (topic) {
      case SIGNING_REQUESTED -> sign(envelopes.read("SigningRequested", topic, message));
      case TERMS_VOID_REQUESTED -> voidTerms(envelopes.read("TermsVoidRequested", topic, message));
      case SIGNING_COMPLETED -> completed(envelopes.read("SigningCompleted", topic, message));
      default -> status(envelopes.read("StatusChanged", topic, message));
    }
  }

  private void sign(JsonNode event) {
    JsonNode data = event.get("data");
    if (!data.has("termsVersion") || !data.has("termsDigest")) {
      throw new InvalidEventException("the command names no version of the terms");
    }
    signings.requested(
        Envelopes.delivery(event),
        UUID.fromString(data.get("commandId").asString()),
        data.get("termsVersion").asString(),
        data.get("termsDigest").asString());
  }

  private void voidTerms(JsonNode event) {
    signings.voidRequested(
        Envelopes.delivery(event), UUID.fromString(event.get("data").get("commandId").asString()));
  }

  private void completed(JsonNode event) {
    JsonNode data = event.get("data");
    signings.completed(
        Envelopes.delivery(event),
        UUID.fromString(data.get("operationId").asString()),
        data.get("outcome").asString().equals("SUCCEEDED"));
  }

  private void status(JsonNode event) {
    Instant at;
    try {
      at = Instant.parse(event.get("time").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("the time of the event is not a time", impossible);
    }
    JsonNode data = event.get("data");
    lifecycle.statusChanged(
        Envelopes.delivery(event),
        data.get("status").asString(),
        data.get("decisionMade").asBoolean(),
        at);
  }
}
