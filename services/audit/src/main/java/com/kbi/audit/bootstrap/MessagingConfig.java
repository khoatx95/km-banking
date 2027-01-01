package com.kbi.audit.bootstrap;

import com.kbi.audit.adapter.in.messaging.DeadLetterConsumer;
import com.kbi.audit.adapter.in.messaging.EventContract;
import com.kbi.audit.adapter.in.messaging.EventDecoder;
import com.kbi.audit.adapter.in.messaging.InvalidEventException;
import com.kbi.audit.adapter.in.messaging.Topics;
import com.kbi.audit.adapter.out.messaging.ListenerReplaySwitch;
import com.kbi.audit.application.port.out.ReplaySwitch;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Arrays;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import tools.jackson.databind.json.JsonMapper;

/** Consumers, their retries and dead letters, and the topics the service owns. */
@Configuration(proxyBeanMethods = false)
class MessagingConfig {
  private static final int PARTITIONS = 3;
  private static final String RETENTION = "604800000";

  @Bean
  Topics topics(AuditProperties properties) {
    return new Topics(properties.sources());
  }

  @Bean
  EventDecoder eventDecoder(JsonMapper json) {
    return new EventDecoder(new EventContract(json));
  }

  /**
   * The topics this service owns: its events, its dead letters (PRD-003 FR-005) and the heartbeat
   * of its outbox connector (deploy/local/connect/connector.json).
   */
  @Bean
  KafkaAdmin.NewTopics ownTopics(Topics topics) {
    return new KafkaAdmin.NewTopics(
        Stream.concat(
                Stream.of("audit.legal-hold-changed.v1", "audit.heartbeat.audit"),
                Stream.concat(
                    Arrays.stream(topics.deadLetters()),
                    Arrays.stream(topics.checkpointDeadLetters())))
            .map(name ->
                TopicBuilder.name(name)
                    .partitions(PARTITIONS)
                    .replicas(1)
                    .config("retention.ms", RETENTION)
                    .build())
            .toArray(NewTopic[]::new));
  }

  /** 3 retries after 1, 5 and 25 seconds, then the dead-letter topic of this consumer. */
  @Bean
  CommonErrorHandler errorHandler(KafkaTemplate<Object, Object> kafka, MeterRegistry metrics) {
    var recoverer =
        new DeadLetterPublishingRecoverer(
            kafka,
            (received, failure) -> {
              metrics.counter("kbi.audit.dead.letters", "topic", received.topic()).increment();
              return new TopicPartition(Topics.deadLetterOf(received.topic()), -1);
            });
    var backOff = new ExponentialBackOffWithMaxRetries(3);
    backOff.setInitialInterval(1000);
    backOff.setMultiplier(5);
    backOff.setMaxInterval(25_000);
    var handler = new DefaultErrorHandler(recoverer, backOff);
    handler.addNotRetryableExceptions(InvalidEventException.class);
    return handler;
  }

  @Bean
  ConcurrentKafkaListenerContainerFactory<String, String> batchContainerFactory(
      ConsumerFactory<String, String> consumers, CommonErrorHandler errorHandler) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
    factory.setConsumerFactory(consumers);
    factory.setBatchListener(true);
    factory.setCommonErrorHandler(errorHandler);
    return factory;
  }

  @Bean
  ConcurrentKafkaListenerContainerFactory<String, String> replayContainerFactory(
      ConsumerFactory<String, String> consumers) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
    factory.setConsumerFactory(consumers);
    // With nothing left to read for this long, the replay stops.
    factory.getContainerProperties().setIdleEventInterval(5000L);
    var backOff = new ExponentialBackOffWithMaxRetries(3);
    backOff.setInitialInterval(1000);
    backOff.setMultiplier(5);
    factory.setCommonErrorHandler(new DefaultErrorHandler(backOff));
    return factory;
  }

  @Bean
  ReplaySwitch replaySwitch(KafkaListenerEndpointRegistry listeners) {
    // The replay runs only when an operator asks: a later restart of the context must not start it.
    listeners.setAlwaysStartAfterRefresh(false);
    return new ListenerReplaySwitch(listeners, DeadLetterConsumer.ID);
  }
}
