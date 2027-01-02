package com.kbi.identity.adapter.in.messaging;

import com.kbi.identity.application.port.in.RecoveryResultUseCase;
import com.kbi.identity.domain.EkycOutcome;
import com.kbi.identity.domain.ReviewDecision;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The results of ekyc and review about a recovery. */
@Component
public class RecoveryResultConsumer {
  public static final String EKYC_CHECKED = "ekyc.recovery-checked.v1";
  public static final String REVIEW_DECIDED = "review.recovery-decided.v1";

  private final RecoveryResultUseCase results;
  private final Envelopes envelopes;

  /** Creates it from its collaborators. */
  public RecoveryResultConsumer(RecoveryResultUseCase results, EventContract contract) {
    this.results = results;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "recovery-checked", idIsGroup = false, topics = EKYC_CHECKED)
  void ekycChecked(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "recovery-decided", idIsGroup = false, topics = REVIEW_DECIDED)
  void reviewDecided(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  void handle(String topic, String message) {
    if (EKYC_CHECKED.equals(topic)) {
      JsonNode event = envelopes.read("RecoveryChecked", topic, message);
      JsonNode data = event.get("data");
      results.ekycChecked(
          Envelopes.delivery(event),
          id(data, "commandId"),
          id(data, "recoveryId"),
          EkycOutcome.valueOf(data.get("outcome").asString()),
          id(data, "checkId"));
    } else {
      JsonNode event = envelopes.read("RecoveryDecided", topic, message);
      JsonNode data = event.get("data");
      results.reviewDecided(
          Envelopes.delivery(event),
          id(data, "commandId"),
          id(data, "recoveryId"),
          ReviewDecision.valueOf(data.get("outcome").asString()));
    }
  }

  private static UUID id(JsonNode data, String name) {
    return UUID.fromString(data.get(name).asString());
  }
}
