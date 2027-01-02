package com.kbi.review.adapter.in.messaging;

import com.kbi.review.application.port.in.RecoveryCaseUseCase;
import com.kbi.review.domain.RecoveryReview;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The commands and statuses of the recoveries of identity. */
@Component
public class RecoveryConsumer {
  /** The command to open a case about a recovery. */
  public static final String REVIEW_REQUESTED = "identity.recovery-review-requested.v1";

  /** The status of a recovery. */
  public static final String STATUS_CHANGED = "identity.recovery-status-changed.v1";

  private final RecoveryCaseUseCase recoveries;
  private final Envelopes envelopes;

  /** Creates the consumer from its collaborators. */
  public RecoveryConsumer(RecoveryCaseUseCase recoveries, EventContract contract) {
    this.recoveries = recoveries;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "recovery-review-requested", idIsGroup = false, topics = REVIEW_REQUESTED)
  void reviewRequested(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "recovery-status-changed", idIsGroup = false, topics = STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  /** Reads and applies one event of the two topics. */
  void handle(String topic, String message) {
    if (REVIEW_REQUESTED.equals(topic)) {
      open(envelopes.read("RecoveryReviewRequested", topic, message));
    } else {
      JsonNode event = envelopes.read("RecoveryStatusChanged", topic, message);
      JsonNode data = event.get("data");
      recoveries.changed(
          Envelopes.delivery(event),
          id(data, "recoveryId"),
          data.get("status").asString(),
          time(event.get("time")));
    }
  }

  private void open(JsonNode event) {
    JsonNode data = event.get("data");
    recoveries.openCase(
        Envelopes.delivery(event),
        id(data, "commandId"),
        new RecoveryReview(
            id(data, "recoveryId"), id(data, "checkId"), objection(data.path("objection"))),
        data.get("reasonCodes").valueStream().map(JsonNode::asString).toList());
  }

  private static RecoveryReview.@Nullable Objection objection(JsonNode data) {
    if (data.isMissingNode()) {
      return null;
    }
    JsonNode staff = data.path("staff");
    return new RecoveryReview.Objection(
        RecoveryReview.Source.valueOf(data.get("source").asString()),
        time(data.get("at")),
        data.get("duringWait").asBoolean(),
        staff.isMissingNode() ? null : staff.asString());
  }

  private static UUID id(JsonNode data, String field) {
    return UUID.fromString(data.get(field).asString());
  }

  private static Instant time(JsonNode written) {
    try {
      return Instant.parse(written.asString());
    } catch (DateTimeParseException impossible) {
      throw new InvalidEventException("a time of the event is not a time", impossible);
    }
  }
}
