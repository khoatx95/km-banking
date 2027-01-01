package com.kbi.audit.adapter.in.messaging;

import com.kbi.audit.application.port.in.RecordEventsUseCase;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.event.ListenerContainerIdleEvent;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * The replay of dead letters. It stands still until an operator starts it, runs the same steps as
 * the first delivery, and stops again when nothing is left (SAD-003 Consuming).
 */
@Component
public class DeadLetterConsumer {
  public static final String ID = "audit-replay";

  private static final Logger LOG = LoggerFactory.getLogger(DeadLetterConsumer.class);

  private final RecordEventsUseCase record;
  private final LifecycleConsumer lifecycle;
  private final EventDecoder decoder;
  private final Topics topics;
  private final KafkaListenerEndpointRegistry listeners;

  /** Creates the dead letter consumer from its collaborators. */
  public DeadLetterConsumer(
      RecordEventsUseCase record,
      LifecycleConsumer lifecycle,
      EventDecoder decoder,
      Topics topics,
      KafkaListenerEndpointRegistry listeners) {
    this.record = record;
    this.lifecycle = lifecycle;
    this.decoder = decoder;
    this.topics = topics;
    this.listeners = listeners;
  }

  /** The dead-letter topics a replay reads. */
  public String[] topics() {
    return topics.deadLetters();
  }

  @KafkaListener(
      id = ID,
      groupId = ID,
      autoStartup = "false",
      topics = "#{__listener.topics()}",
      containerFactory = "replayContainerFactory")
  void consume(
      ConsumerRecord<String, String> received,
      @Header(KafkaHeaders.DLT_ORIGINAL_TOPIC) String originalTopic) {
    try {
      switch (originalTopic) {
        case Topics.STATUS_CHANGED -> lifecycle.statusChanged(originalTopic, received.value());
        case Topics.ACCOUNT_CLOSED -> lifecycle.accountClosed(originalTopic, received.value());
        default -> record.record(List.of(decoder.auditRecorded(originalTopic, received.value())));
      }
    } catch (InvalidEventException broken) {
      // It stays on the dead-letter topic for its 7 days.
      LOG.warn(
          "a dead letter at {}-{} offset {} is still invalid: {}",
          received.topic(),
          received.partition(),
          received.offset(),
          broken.getMessage());
    }
  }

  @EventListener(condition = "event.listenerId.startsWith('audit-replay')")
  void idle(ListenerContainerIdleEvent event) {
    var container = listeners.getListenerContainer(ID);
    if (container != null) {
      container.stop(() -> LOG.info("dead-letter replay finished"));
    }
  }
}
