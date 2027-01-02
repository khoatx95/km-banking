package com.kbi.document.adapter.in.messaging;

import com.kbi.document.application.port.in.LifecycleUseCase;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Follows the closing of accounts, legal holds and the recoveries of credentials. */
@Component
public class LifecycleConsumer {
  /** The events that say an account is closed. */
  public static final String ACCOUNT_CLOSED = "provisioning.account-closed.v1";

  /** The events that place or lift a legal hold. */
  public static final String LEGAL_HOLD_CHANGED = "audit.legal-hold-changed.v1";

  /** The status of a recovery of credentials. */
  public static final String RECOVERY_CHANGED = "identity.recovery-status-changed.v1";

  private final LifecycleUseCase lifecycle;
  private final Envelopes envelopes;

  /** Creates the lifecycle consumer from its collaborators. */
  public LifecycleConsumer(LifecycleUseCase lifecycle, EventContract contract) {
    this.lifecycle = lifecycle;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "account-closed", idIsGroup = false, topics = ACCOUNT_CLOSED)
  void accountClosed(ConsumerRecord<String, String> received) {
    accountClosed(received.topic(), received.value());
  }

  void accountClosed(String topic, String message) {
    JsonNode event = envelopes.read("AccountClosed", topic, message);
    JsonNode data = event.get("data");
    LocalDate closedOn;
    try {
      closedOn = LocalDate.parse(data.get("closedOn").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("closedOn is not a date", impossible);
    }
    lifecycle.accountClosed(Envelopes.delivery(event), closedOn);
  }

  @KafkaListener(id = "recovery-status-changed", idIsGroup = false, topics = RECOVERY_CHANGED)
  void recoveryChanged(ConsumerRecord<String, String> received) {
    recoveryChanged(received.topic(), received.value());
  }

  void recoveryChanged(String topic, String message) {
    JsonNode event = envelopes.read("RecoveryStatusChanged", topic, message);
    JsonNode data = event.get("data");
    Instant at;
    try {
      at = Instant.parse(event.get("time").asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("time is not a time", impossible);
    }
    lifecycle.recoveryChanged(
        Envelopes.delivery(event),
        UUID.fromString(data.get("recoveryId").asString()),
        data.get("status").asString(),
        at);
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
