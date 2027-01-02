package com.kbi.notification.adapter.in.messaging;

import com.kbi.notification.application.port.in.RecoveryUseCase;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** What identity publishes about suspensions and recoveries. */
@Component
public class RecoveryConsumer {
  /** The credentials of an application stopped working. */
  public static final String SUSPENDED = "identity.credentials-suspended.v1";

  /** The status of a recovery. */
  public static final String STATUS_CHANGED = "identity.recovery-status-changed.v1";

  private final RecoveryUseCase recoveries;
  private final Envelopes envelopes;

  /** Creates the consumer from its collaborators. */
  public RecoveryConsumer(RecoveryUseCase recoveries, EventContract contract) {
    this.recoveries = recoveries;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "credentials-suspended", idIsGroup = false, topics = SUSPENDED)
  void credentialsSuspended(ConsumerRecord<String, String> received) {
    suspended(received.topic(), received.value());
  }

  @KafkaListener(id = "recovery-status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void recoveryStatusChanged(ConsumerRecord<String, String> received) {
    changed(received.topic(), received.value());
  }

  void suspended(String topic, String message) {
    JsonNode event = envelopes.read("CredentialsSuspended", topic, message);
    recoveries.suspended(Envelopes.delivery(event));
  }

  void changed(String topic, String message) {
    JsonNode event = envelopes.read("RecoveryStatusChanged", topic, message);
    JsonNode data = event.get("data");
    recoveries.changed(
        Envelopes.delivery(event),
        UUID.fromString(data.get("recoveryId").asString()),
        data.get("status").asString());
  }
}
