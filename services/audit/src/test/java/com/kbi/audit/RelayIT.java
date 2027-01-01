package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.audit.application.port.in.CleanUpUseCase;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.core.type.TypeReference;

/**
 * The outbox reaches Kafka through the Debezium connector of the local stack. The connector
 * settings are the ones that are deployed; only TLS and SASL are off here, which the platform test
 * covers.
 */
// One instance for the class, so the service has migrated its database before the relay starts.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RelayIT extends Stack {
  private static final String TOPIC = "audit.legal-hold-changed.v1";
  private static final Path TEMPLATE = Path.of("../../deploy/local/connect/connector.json");

  @Autowired CleanUpUseCase cleanUp;

  private GenericContainer<?> connect;

  @BeforeAll
  void startRelay() throws IOException {
    connect =
        new GenericContainer<>(DockerImageName.parse(Containers.KAFKA_IMAGE))
            .withNetwork(Containers.NETWORK)
            .withExposedPorts(8083)
            .withEnv("CONNECT_AUDIT_RELAY_PASSWORD", "relay-password")
            .withCopyFileToContainer(
                MountableFile.forHostPath("target/debezium/debezium-connector-postgres"),
                "/opt/connect-plugins/debezium-connector-postgres")
            .withCopyFileToContainer(
                MountableFile.forClasspathResource("connect-worker.properties"),
                "/tmp/worker.properties")
            .withCopyToContainer(Transferable.of(connector()), "/tmp/connector.json")
            .withCreateContainerCmdModifier(
                command -> command.withEntrypoint("/opt/kafka/bin/connect-standalone.sh"))
            .withCommand("/tmp/worker.properties", "/tmp/connector.json")
            .waitingFor(
                Wait.forHttp("/connectors/audit-outbox/status")
                    .forPort(8083)
                    .forResponsePredicate(
                        body -> body.split("\"state\":\"RUNNING\"", -1).length > 2)
                    .withStartupTimeout(Duration.ofMinutes(2)));
    connect.start();
  }

  @AfterAll
  void stopRelay() {
    connect.stop();
  }

  @Test
  @Tag("CONS-004")
  @Tag("MSG-001")
  @Tag("MSG-003")
  @Tag("CONTRACT-005")
  void confirmedHoldIsPublishedToItsTopicWithItsKey() {
    UUID application = UUID.randomUUID();
    String body =
        "{\"applicationId\":\""
            + application
            + "\",\"change\":\"PLACE\",\"reasonCode\":\"DISPUTE\",\"caseReference\":\"CASE-9\"}";
    String request =
        api().post("/v1/legal-holds", compliance("c-ask"), body).json().get("requestId").asString();

    api().post("/v1/legal-holds/" + request + "/confirmations", compliance("c-two"), "");

    var published =
        await()
            .atMost(Duration.ofSeconds(60))
            .until(() -> published(application), found -> !found.isEmpty())
            .getFirst();
    var event = Events.JSON.readTree(published.value());
    assertThat(Contracts.problems("asyncapi.yaml", "LegalHoldChanged", event)).isEmpty();
    assertThat(event.get("source").asString()).isEqualTo("/audit");
    assertThat(event.get("data").get("requestId").asString()).isEqualTo(request);
    assertThat(published.key()).isEqualTo(application.toString());
    assertThat(published.headers().lastHeader("id")).isNotNull();
  }

  @Test
  @Tag("JOB-004")
  @Tag("CONS-004")
  void publishedRowsAreRemovedAfterSevenDaysWhileTheConnectorIsClose() {
    UUID id = UUID.randomUUID();
    owner()
        .sql(
            "insert into outbox_event (id, topic, message_key, payload, sequence_number,"
                + " created_at, updated_at) values (:id, :topic, 'old', '{}', :number, now() -"
                + " interval '8 days', now())")
        .param("id", id)
        .param("topic", TOPIC)
        .param("number", 9_000_000L)
        .update();

    await()
        .atMost(Duration.ofSeconds(150))
        .pollInterval(Duration.ofSeconds(5))
        .untilAsserted(() -> {
          cleanUp.cleanUp();
          assertThat(
                  runtime()
                      .sql("select count(*) from outbox_event where id = :id")
                      .param("id", id)
                      .query(Long.class)
                      .single())
              .isZero();
        });
  }

  private static List<ConsumerRecord<String, String>> published(UUID application) {
    try (var consumer =
        new KafkaConsumer<>(
            Map.<String, Object>of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                Containers.KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,
                "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest"),
            new StringDeserializer(),
            new StringDeserializer())) {
      consumer.subscribe(List.of(TOPIC));
      var found = new java.util.ArrayList<ConsumerRecord<String, String>>();
      for (int round = 0; round < 4; round++) {
        consumer
            .poll(Duration.ofMillis(500))
            .forEach(record -> {
              if (application.toString().equals(record.key())) {
                found.add(record);
              }
            });
      }
      return found;
    }
  }

  /** The deployed template, filled as delivery fills it, without TLS and SASL. */
  private static String connector() throws IOException {
    String filled =
        Files.readString(TEMPLATE, StandardCharsets.UTF_8)
            .replace("@SERVICE@", "audit")
            .replace("@UPPER@", "AUDIT")
            .replace("@DB_HOST@", "audit-db")
            .replace("@DB_NAME@", "audit")
            .replace("@DB_RELAY@", "audit_relay");
    Map<String, String> settings =
        Events.JSON.readValue(filled, new TypeReference<LinkedHashMap<String, String>>() {});
    Map<String, String> plain =
        settings.entrySet().stream()
            .filter(setting -> !setting.getKey().startsWith("producer.override."))
            .filter(setting -> !setting.getKey().startsWith("database.ssl"))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    plain.put("database.sslmode", "disable");
    return Events.JSON.writeValueAsString(Map.of("name", "audit-outbox", "config", plain));
  }
}
