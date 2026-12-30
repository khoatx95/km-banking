package com.kbi.provisioning.adapter.in.messaging;

import com.kbi.provisioning.application.port.in.LifecycleUseCase;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Follows the closing of accounts and legal holds. */
@Component
public class LifecycleConsumer {
  /** The events that place or lift a legal hold. */
  public static final String LEGAL_HOLD_CHANGED = "audit.legal-hold-changed.v1";

  private final LifecycleUseCase lifecycle;
  private final Envelopes envelopes;

  /** Creates the lifecycle consumer from its collaborators. */
  public LifecycleConsumer(LifecycleUseCase lifecycle, EventContract contract) {
    this.lifecycle = lifecycle;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "legal-hold-changed", idIsGroup = false, topics = LEGAL_HOLD_CHANGED)
  void legalHoldChanged(ConsumerRecord<String, String> received) {
    legalHoldChanged(received.topic(), received.value());
  }

  void legalHoldChanged(String topic, String message) {
    JsonNode event = envelopes.read("LegalHoldChanged", topic, message);
    lifecycle.legalHoldChanged(
        Envelopes.delivery(event),
        UUID.fromString(event.get("data").get("requestId").asString()),
        event.get("data").get("change").asString().equals("PLACE"));
  }
}
