package com.kbi.document.adapter.in.messaging;

import java.util.List;
import java.util.stream.Stream;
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
  /** The listener and consumer group of the replay. */
  public static final String ID = "document-replay";

  /** The dead-letter topics, one for each consumed topic (SAD-003 Contracts). */
  public static final List<String> DEAD_LETTER_TOPICS =
      Stream.of(
              CommandConsumer.SIGNING_REQUESTED,
              CommandConsumer.TERMS_VOID_REQUESTED,
              CommandConsumer.SIGNING_COMPLETED,
              CommandConsumer.STATUS_CHANGED,
              LifecycleConsumer.ACCOUNT_CLOSED,
              LifecycleConsumer.LEGAL_HOLD_CHANGED,
              LifecycleConsumer.RECOVERY_CHANGED)
          .map(DeadLetterConsumer::deadLetterOf)
          .toList();

  private static final Logger LOG = LoggerFactory.getLogger(DeadLetterConsumer.class);

  private final CommandConsumer commands;
  private final LifecycleConsumer lifecycle;
  private final KafkaListenerEndpointRegistry listeners;

  /** Creates the dead letter consumer from its collaborators. */
  public DeadLetterConsumer(
      CommandConsumer commands,
      LifecycleConsumer lifecycle,
      KafkaListenerEndpointRegistry listeners) {
    this.commands = commands;
    this.lifecycle = lifecycle;
    this.listeners = listeners;
  }

  /** {@code document.<source-service>-<event-name>.v<major>.dlt}. */
  public static String deadLetterOf(String topic) {
    return "document." + topic.replaceFirst("\\.", "-") + ".dlt";
  }

  /** The dead-letter topics a replay reads. */
  public String[] topics() {
    return DEAD_LETTER_TOPICS.toArray(String[]::new);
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
        case LifecycleConsumer.ACCOUNT_CLOSED ->
            lifecycle.accountClosed(originalTopic, received.value());
        case LifecycleConsumer.LEGAL_HOLD_CHANGED ->
            lifecycle.legalHoldChanged(originalTopic, received.value());
        case LifecycleConsumer.RECOVERY_CHANGED ->
            lifecycle.recoveryChanged(originalTopic, received.value());
        default -> commands.handle(originalTopic, received.value());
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

  @EventListener(condition = "event.listenerId.startsWith('document-replay')")
  void idle(ListenerContainerIdleEvent event) {
    var container = listeners.getListenerContainer(ID);
    if (container != null) {
      container.stop(() -> LOG.info("dead-letter replay finished"));
    }
  }
}
