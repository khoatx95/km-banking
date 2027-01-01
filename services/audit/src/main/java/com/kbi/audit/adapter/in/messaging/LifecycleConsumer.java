package com.kbi.audit.adapter.in.messaging;

import com.kbi.audit.application.port.in.RecordLifecycleUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Follows the end of applications, from which their record periods run. */
@Component
public class LifecycleConsumer {
  private final RecordLifecycleUseCase lifecycle;
  private final EventDecoder decoder;

  /** Creates the lifecycle consumer from its collaborators. */
  public LifecycleConsumer(RecordLifecycleUseCase lifecycle, EventDecoder decoder) {
    this.lifecycle = lifecycle;
    this.decoder = decoder;
  }

  @KafkaListener(id = "status-changed", idIsGroup = false, topics = Topics.STATUS_CHANGED)
  void statusChanged(ConsumerRecord<String, String> received) {
    statusChanged(received.topic(), received.value());
  }

  void statusChanged(String topic, String message) {
    EventDecoder.StatusChange change = decoder.statusChanged(topic, message);
    lifecycle.statusChanged(change.applicationId(), change.status(), change.decided(), change.at());
  }

  @KafkaListener(id = "account-closed", idIsGroup = false, topics = Topics.ACCOUNT_CLOSED)
  void accountClosed(ConsumerRecord<String, String> received) {
    accountClosed(received.topic(), received.value());
  }

  void accountClosed(String topic, String message) {
    EventDecoder.AccountClosure closure = decoder.accountClosed(topic, message);
    lifecycle.accountClosed(closure.applicationId(), closure.closedOn());
  }
}
