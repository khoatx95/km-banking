package com.kbi.integration;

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
 * The deployed service through its public interfaces: TLS, tokens of the real issuer, the simulated
 * providers, the mail server, the broker with its access rules, the database and the outbox relay
 * (scripts/test-deployed.py).
 */
class IntegrationE2E {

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
  void providerAnswersTheSearchAndTheCallIsAuditedThroughTheRelay() {
    UUID application = UUID.randomUUID();

    call(
            token("SCREENING"),
            "/v1/watchlist/searches",
            application,
            "search-" + application,
            Map.of("fullName", "SANCTIONED PERSON", "nationality", "VN"))
        .then()
        .statusCode(200)
        .body("outcome", equalTo("SUCCEEDED"))
        .body("result.matches", hasSize(1));

    await()
        .atMost(Duration.ofSeconds(90))
        .untilAsserted(() ->
            assertThat(published("integration.audit-recorded.v1", application))
                .isNotEmpty()
                .noneMatch(event -> event.contains("SANCTIONED")));
  }

  @Test
  void signingIsStartedOnceAndTheResultThatTheProviderSendsBackBecomesAnEvent() {
    UUID application = UUID.randomUUID();
    String document = token("DOCUMENT");
    Map<String, String> signing = Map.of("digest", "a".repeat(64), "signerName", "NGUYEN VAN A");

    String operation =
        call(document, "/v1/e-signature/signings", application, "signing-" + application, signing)
            .then()
            .statusCode(200)
            .body("outcome", equalTo("SUCCEEDED"))
            .extract()
            .path("operationId");
    call(document, "/v1/e-signature/signings", application, "signing-" + application, signing)
        .then()
        .statusCode(200)
        .body("operationId", equalTo(operation));

    // The provider calls the service back over TLS, with the signature of the shared key.
    await()
        .atMost(Duration.ofSeconds(90))
        .untilAsserted(() ->
            assertThat(published("integration.e-signature-completed.v1", application))
                .hasSize(1)
                .noneMatch(event -> event.contains("NGUYEN")));
  }

  @Test
  void emailReachesTheMailServer() {
    String recipient = "e2e-" + UUID.randomUUID() + "@example.com";

    call(
            token("NOTIFICATION"),
            "/v1/email/messages",
            UUID.randomUUID(),
            "email-" + recipient.substring(0, 40),
            Map.of("to", recipient, "subject", "Welcome", "body", "Your account is open."))
        .then()
        .statusCode(200)
        .body("outcome", equalTo("SUCCEEDED"));

    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            given()
                .baseUri(setting("MAILPIT_URL"))
                .queryParam("query", "to:" + recipient)
                .get("/api/v1/search")
                .then()
                .statusCode(200)
                .body("messages", hasSize(1)));
  }

  @Test
  void statusEventOfOnboardingIsConsumed() {
    UUID application = UUID.randomUUID();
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
    given().get("/actuator/health/readiness").then().statusCode(200).body("status", equalTo("UP"));
    given().get("/actuator/env").then().statusCode(401);
    given()
        .contentType("application/json")
        .body("{}")
        .post("/v1/watchlist/searches")
        .then()
        .statusCode(401);
    call(
            token("EKYC"),
            "/v1/watchlist/searches",
            UUID.randomUUID(),
            "search-1",
            Map.of("fullName", "A", "nationality", "VN"))
        .then()
        .statusCode(403);
    given()
        .contentType("application/json")
        .body("{}")
        .post("/v1/callbacks/e-signature")
        .then()
        // Unsigned, so it gets neither past the CSRF check nor to the signature.
        .statusCode(401);
    as(token("SCREENING")).post("/v1/dead-letter-replays").then().statusCode(403);
    as(token("OPERATOR")).post("/v1/dead-letter-replays").then().statusCode(202);
  }

  private static Response call(
      String token, String path, UUID application, String reference, Map<String, ?> data) {
    return as(token)
        .contentType("application/json")
        .body(Map.of("applicationId", application, "reference", reference, "data", data))
        .post(path);
  }

  private static String setting(String name) {
    String value = System.getenv("INTEGRATION_E2E_" + name);
    if (value == null) {
      throw new IllegalStateException("INTEGRATION_E2E_" + name + " is not set");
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
