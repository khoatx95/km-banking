package com.kbi.audit;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

/** Publishes events the way the other services do. */
final class Events {
  static final JsonMapper JSON = JsonMapper.builder().build();

  private Events() {}

  static Map<String, Object> envelope(
      String service,
      String name,
      long sequence,
      @Nullable UUID application,
      Map<String, Object> data) {
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("specversion", "1.0");
    event.put("id", UUID.randomUUID().toString());
    event.put("source", "/" + service);
    event.put("type", "com.kbi." + service + "." + name + ".v1");
    event.put("time", Instant.now().toString());
    event.put("datacontenttype", "application/json");
    if (application != null) {
      event.put("applicationid", application.toString());
    }
    event.put("sequence", sequence);
    event.put("data", data);
    return event;
  }

  static Map<String, Object> audit(
      String service, long sequence, @Nullable UUID application, String action) {
    return envelope(
        service,
        "audit-recorded",
        sequence,
        application,
        Map.of(
            "actor",
            service,
            "action",
            action,
            "outcome",
            "COMPLETED",
            "reasonCodes",
            List.of("RULE_A"),
            "ruleVersion",
            "rules-1"));
  }

  static void publish(String topic, Map<String, Object> event) {
    publishText(topic, JSON.writeValueAsString(event));
  }

  static void publishText(String topic, String value) {
    try (var producer =
        new KafkaProducer<>(
            Map.<String, Object>of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, Containers.KAFKA.getBootstrapServers()),
            new StringSerializer(),
            new StringSerializer())) {
      producer.send(new ProducerRecord<>(topic, "key", value)).get();
    } catch (ExecutionException failed) {
      throw new IllegalStateException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}
