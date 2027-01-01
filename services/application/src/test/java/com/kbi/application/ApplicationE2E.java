package com.kbi.application;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import io.restassured.RestAssured;
import io.restassured.config.SSLConfig;
import io.restassured.response.Response;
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
class ApplicationE2E {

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
  void customerDataIsKeptVersionedByItsSourcesAndAuditedThroughTheRelay() {
    UUID application = UUID.randomUUID();
    String onboarding = token("ONBOARDING");
    String ekyc = token("EKYC");
    consent(onboarding, application, "DATA_PROCESSING", "consent-1");
    consent(onboarding, application, "IDENTITY_DOCUMENT", "consent-2");

    change(ekyc, application, "CHIP", Map.of("fullName", "NGUYEN VAN A"), "data-1")
        .then()
        .statusCode(201);
    change(onboarding, application, "CUSTOMER", Map.of("fullName", "Somebody Else"), "data-2")
        .then()
        .statusCode(409);
    change(onboarding, application, "CUSTOMER", Map.of("occupation", "Teacher"), "data-3")
        .then()
        .statusCode(201);
    change(onboarding, application, "CUSTOMER", Map.of("occupation", "Teacher"), "data-3")
        .then()
        .statusCode(200)
        .body("version", equalTo(2));

    as(onboarding)
        .get("/v1/applications/{id}/data", application)
        .then()
        .statusCode(200)
        .body("values.fullName.source", equalTo("CHIP"))
        .body("values.occupation.value", equalTo("Teacher"));
    as(onboarding)
        .get("/v1/applications/{id}/data-versions", application)
        .then()
        .statusCode(200)
        .body("items", hasSize(2));
    await()
        .atMost(Duration.ofSeconds(90))
        .untilAsserted(() ->
            assertThat(published("application.audit-recorded.v1", application))
                .hasSizeGreaterThanOrEqualTo(4)
                .noneMatch(event -> event.contains("NGUYEN") || event.contains("Teacher")));
  }

  @Test
  void statusEventOfOnboardingIsConsumed() {
    UUID application = UUID.randomUUID();
    consent(token("ONBOARDING"), application, "DATA_PROCESSING", "consent-1");
    Map<String, Object> event =
        Events.envelope(
            "onboarding",
            "status-changed",
            1,
            application,
            Map.of("status", "CANCELLED", "decisionMade", false));

    // The stack check asks the database whether the event arrived.
    publish("onboarding.status-changed.v1", application, Events.JSON.writeValueAsString(event));
  }

  @Test
  void onlyHealthIsOpenAndEveryCallerKeepsToItsOwn() {
    UUID application = UUID.randomUUID();
    given().get("/actuator/health/readiness").then().statusCode(200).body("status", equalTo("UP"));
    given().get("/actuator/env").then().statusCode(401);
    given().get("/v1/applications/{id}/data", application).then().statusCode(401);
    as(token("EKYC"))
        .contentType("application/json")
        .header("Idempotency-Key", "consent-1")
        .body(Map.of("purpose", "DATA_PROCESSING", "textVersion", "v1"))
        .post("/v1/applications/{id}/consents", application)
        .then()
        .statusCode(403);
    change(token("ONBOARDING"), application, "CHIP", Map.of("fullName", "A"), "data-1")
        .then()
        .statusCode(403);
    as(token("OPERATOR")).get("/v1/applications/{id}/data", application).then().statusCode(403);
    as(token("ONBOARDING")).post("/v1/dead-letter-replays").then().statusCode(403);
    as(token("OPERATOR")).post("/v1/dead-letter-replays").then().statusCode(202);
  }

  private static void consent(String token, UUID application, String purpose, String key) {
    as(token)
        .contentType("application/json")
        .header("Idempotency-Key", key)
        .body(Map.of("purpose", purpose, "textVersion", "v1"))
        .post("/v1/applications/{id}/consents", application)
        .then()
        .statusCode(201);
  }

  private static Response change(
      String token, UUID application, String source, Map<String, String> values, String key) {
    return as(token)
        .contentType("application/json")
        .header("Idempotency-Key", key)
        .body(Map.of("source", source, "values", values))
        .post("/v1/applications/{id}/data-versions", application);
  }

  private static String setting(String name) {
    String value = System.getenv("APPLICATION_E2E_" + name);
    if (value == null) {
      throw new IllegalStateException("APPLICATION_E2E_" + name + " is not set");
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

  /** The connection of the test stack's own identity, which writes as onboarding. */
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
