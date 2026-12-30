package com.kbi.provisioning.adapter.in.messaging;

import com.kbi.provisioning.application.port.in.EvidenceUseCase;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** What risk, review and document publish about an application. */
@Component
public class EvidenceConsumer {
  /** The decisions of the rules. */
  public static final String DECISION_MADE = "risk.decision-made.v1";

  /** The answers of the reviewers. */
  public static final String CASE_DECIDED = "review.case-decided.v1";

  /** The signatures of the terms. */
  public static final String TERMS_SIGNED = "document.terms-signed.v1";

  /** The voided signatures. */
  public static final String TERMS_VOIDED = "document.terms-voided.v1";

  private final EvidenceUseCase evidence;
  private final Envelopes envelopes;

  /** Creates the evidence consumer from its collaborators. */
  public EvidenceConsumer(EvidenceUseCase evidence, EventContract contract) {
    this.evidence = evidence;
    this.envelopes = new Envelopes(contract);
  }

  @KafkaListener(id = "decision-made", idIsGroup = false, topics = DECISION_MADE)
  void decisionMade(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "case-decided", idIsGroup = false, topics = CASE_DECIDED)
  void caseDecided(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "terms-signed", idIsGroup = false, topics = TERMS_SIGNED)
  void termsSigned(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  @KafkaListener(id = "terms-voided", idIsGroup = false, topics = TERMS_VOIDED)
  void termsVoided(ConsumerRecord<String, String> received) {
    handle(received.topic(), received.value());
  }

  /** Reads and applies one event of the four topics. */
  void handle(String topic, String message) {
    switch (topic) {
      case DECISION_MADE -> {
        JsonNode event = envelopes.read("RiskDecisionMade", topic, message);
        evidence.decided(
            Envelopes.delivery(event),
            UUID.fromString(data(event, "decisionId")),
            data(event, "outcome"),
            CommandConsumer.time(event.get("time").asString()));
      }
      case CASE_DECIDED -> {
        JsonNode event = envelopes.read("ReviewCaseDecided", topic, message);
        evidence.reviewed(
            Envelopes.delivery(event),
            data(event, "outcome"),
            CommandConsumer.time(event.get("time").asString()));
      }
      case TERMS_SIGNED -> {
        JsonNode event = envelopes.read("TermsSigned", topic, message);
        evidence.signed(
            Envelopes.delivery(event),
            data(event, "termsDigest"),
            CommandConsumer.time(event.get("time").asString()));
      }
      default -> {
        JsonNode event = envelopes.read("TermsVoided", topic, message);
        evidence.voided(
            Envelopes.delivery(event), CommandConsumer.time(event.get("time").asString()));
      }
    }
  }

  private static String data(JsonNode event, String field) {
    return event.get("data").get(field).asString();
  }
}
