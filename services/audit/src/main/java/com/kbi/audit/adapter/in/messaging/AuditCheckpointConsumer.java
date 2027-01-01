package com.kbi.audit.adapter.in.messaging;

import com.kbi.audit.application.port.in.RecordCheckpointUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Notes each service's checkpoint. */
@Component
public class AuditCheckpointConsumer {
  private final RecordCheckpointUseCase checkpoints;
  private final EventDecoder decoder;
  private final Topics topics;

  /** Creates the audit checkpoint consumer from its collaborators. */
  public AuditCheckpointConsumer(
      RecordCheckpointUseCase checkpoints, EventDecoder decoder, Topics topics) {
    this.checkpoints = checkpoints;
    this.decoder = decoder;
    this.topics = topics;
  }

  /** The checkpoint topics this listener reads. */
  public String[] topics() {
    return topics.checkpoints();
  }

  @KafkaListener(id = "audit-checkpointed", idIsGroup = false, topics = "#{__listener.topics()}")
  void consume(ConsumerRecord<String, String> received) {
    EventDecoder.Checkpoint checkpoint = decoder.checkpoint(received.topic(), received.value());
    checkpoints.checkpoint(checkpoint.service(), checkpoint.committed());
  }
}
