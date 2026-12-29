package com.kbi.audit.adapter.in.messaging;

import com.kbi.audit.application.port.in.RecordEventsUseCase;
import com.kbi.audit.domain.AuditEvent;
import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.BatchListenerFailedException;
import org.springframework.stereotype.Component;

/** Records the audit events of the services, a batch at a time (SAD-003 Audit log). */
@Component
public class AuditRecordedConsumer {
  private final RecordEventsUseCase record;
  private final EventDecoder decoder;
  private final Topics topics;

  /** Creates the audit recorded consumer from its collaborators. */
  public AuditRecordedConsumer(RecordEventsUseCase record, EventDecoder decoder, Topics topics) {
    this.record = record;
    this.decoder = decoder;
    this.topics = topics;
  }

  /** The audit topics this listener reads. */
  public String[] topics() {
    return topics.auditRecorded();
  }

  @KafkaListener(
      id = "audit-recorded",
      idIsGroup = false,
      topics = "#{__listener.topics()}",
      containerFactory = "batchContainerFactory")
  void consume(List<ConsumerRecord<String, String>> records) {
    List<AuditEvent> events = new ArrayList<>(records.size());
    for (ConsumerRecord<String, String> received : records) {
      try {
        events.add(decoder.auditRecorded(received.topic(), received.value()));
      } catch (InvalidEventException broken) {
        // What came before is kept; the broken event goes to the dead letters.
        record.record(events);
        throw new BatchListenerFailedException("the event is invalid", broken, received);
      }
    }
    record.record(events);
  }
}
