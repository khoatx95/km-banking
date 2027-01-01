package com.kbi.audit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;

import io.restassured.RestAssured;
import io.restassured.config.SSLConfig;
import io.restassured.specification.RequestSpecification;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The deployed service through its public interfaces: TLS, tokens of the real issuer, the broker
 * with its access rules, the database and the outbox relay (scripts/test-deployed.py).
 */
class AuditE2E {

  @BeforeAll
  static void trustTheStack() throws IOException, GeneralSecurityException {
    KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
    trusted.load(null, null);
    try (InputStream pem = Files.newInputStream(Path.of(setting("CA")))) {
      trusted.setCertificateEntry(
          "authority", CertificateFactory.getInstance("X.509").generateCertificate(pem));
    }
    RestAssured.config = RestAssured.config().sslConfig(SSLConfig.sslConfig().trustStore(trusted));
    RestAssured.baseURI = setting("BASE_URL");
  }

  @Test
  void eventOfAnotherServiceIsRecordedAndFoundByTheAuditor() {
    UUID application = UUID.randomUUID();
    var event = Events.audit("onboarding", 1, application, "application-submitted");

    publish("onboarding.audit-recorded.v1", application, Events.JSON.writeValueAsString(event));

    String auditor = token("AUDITOR");
    await()
        .atMost(Duration.ofSeconds(60))
        .untilAsserted(() ->
            as(auditor)
                .queryParam("applicationId", application.toString())
                .get("/v1/audit-entries")
                .then()
                .statusCode(200)
                .body("items.action", hasItem("application-submitted"))
                .body("items.source", hasItem("onboarding")));
  }

  @Test
  void holdIsConfirmedByTwoPeopleRecordedAndPublishedThroughTheRelay() {
    UUID application = UUID.randomUUID();
    String first = token("COMPLIANCE");
    String id =
        as(first)
            .contentType("application/json")
            .body(
                Map.of(
                    "applicationId", application.toString(),
                    "change", "PLACE",
                    "reasonCode", "DISPUTE",
                    "caseReference", "CASE-E2E-1"))
            .post("/v1/legal-holds")
            .then()
            .statusCode(201)
            .extract()
            .path("requestId");

    as(first).post("/v1/legal-holds/{id}/confirmations", id).then().statusCode(403);
    as(token("COMPLIANCE_TWO"))
        .post("/v1/legal-holds/{id}/confirmations", id)
        .then()
        .statusCode(200)
        .body("status", equalTo("IN_EFFECT"));

    as(token("AUDITOR"))
        .queryParam("applicationId", application.toString())
        .get("/v1/audit-entries")
        .then()
        .statusCode(200)
        .body("items.action", hasItems("legal-hold-requested", "legal-hold-confirmed"));
    assertThat(published("audit.legal-hold-changed.v1", application)).isNotEmpty();
  }

  @Test
  void onlyHealthIsOpenAndEveryRoleKeepsToItsOwn() {
    given().get("/actuator/health/readiness").then().statusCode(200).body("status", equalTo("UP"));
    given().get("/actuator/env").then().statusCode(401);
    given().get("/v1/audit-entries").then().statusCode(401);
    as(token("COMPLIANCE")).get("/v1/audit-entries").then().statusCode(403);
    as(token("AUDITOR")).post("/v1/dead-letter-replays").then().statusCode(403);
    as(token("OPERATOR")).post("/v1/dead-letter-replays").then().statusCode(202);
  }

  private static String setting(String name) {
    String value = System.getenv("AUDIT_E2E_" + name);
    if (value == null) {
      throw new IllegalStateException("AUDIT_E2E_" + name + " is not set");
    }
    return value;
  }

  private static RequestSpecification as(String token) {
    return given().auth().oauth2(token);
  }

  private static String token(String caller) {
    return given()
        .formParam("grant_type", "client_credentials")
        .formParam("client_id", setting(caller + "_CLIENT_ID"))
        .formParam("client_secret", setting(caller + "_CLIENT_SECRET"))
        .post(setting("TOKEN_URL"))
        .then()
        .statusCode(200)
        .extract()
        .path("access_token");
  }

  /** The connection of the test stack's own identity, which writes as a source service. */
  private static Map<String, Object> broker() {
    Map<String, Object> settings = new HashMap<>();
    settings.put("bootstrap.servers", setting("KAFKA"));
    settings.put("security.protocol", "SASL_SSL");
    settings.put("sasl.mechanism", "SCRAM-SHA-512");
    settings.put(
        "sasl.jaas.config",
        "org.apache.kafka.common.security.scram.ScramLoginModule required username=\"e2e\""
            + " password=\""
            + setting("KAFKA_PASSWORD")
            + "\";");
    settings.put("ssl.truststore.type", "PEM");
    settings.put("ssl.truststore.location", setting("CA"));
    return settings;
  }

  private static void publish(String topic, UUID key, String value) {
    try (var producer =
        new KafkaProducer<>(broker(), new StringSerializer(), new StringSerializer())) {
      producer.send(new ProducerRecord<>(topic, key.toString(), value)).get();
    } catch (ExecutionException failed) {
      throw new IllegalStateException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  private static List<String> published(String topic, UUID application) {
    Map<String, Object> settings = broker();
    settings.put(ConsumerConfig.GROUP_ID_CONFIG, "e2e-" + UUID.randomUUID());
    settings.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    try (var consumer =
        new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
      consumer.subscribe(List.of(topic));
      for (int round = 0; round < 60; round++) {
        List<String> found = new ArrayList<>();
        for (var record : consumer.poll(Duration.ofSeconds(1))) {
          if (application.toString().equals(record.key())) {
            found.add(record.value());
          }
        }
        if (!found.isEmpty()) {
          return found;
        }
      }
      return List.of();
    }
  }
}
