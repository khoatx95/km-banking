package com.kbi.screening;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;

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
import java.util.concurrent.ThreadLocalRandom;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The deployed service through its public interfaces: TLS, tokens of the real issuer, the database
 * and the outbox relay (scripts/test-deployed.py). A screening needs the application and
 * integration services with data, so the searches are covered by the integration tests.
 */
class ScreeningE2E {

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
  void blocklistIsInForceOnlyAfterAnotherPersonApprovesIt() {
    String first = token("COMPLIANCE");
    String second = token("COMPLIANCE_TWO");
    UUID importId = UUID.randomUUID();
    String number = "0" + ThreadLocalRandom.current().nextLong(10_000_000_000L, 99_999_999_999L);

    as(first)
        .contentType("application/json")
        .body(Map.of("identityNumbers", List.of(number)))
        .put("/v1/blocklist-imports/{id}", importId)
        .then()
        .statusCode(200)
        .body("approved", equalTo(false));
    as(first)
        .contentType("application/json")
        .body(Map.of("identityNumbers", List.of(number)))
        .post("/v1/blocklist-imports/{id}/approval", importId)
        .then()
        .statusCode(403);
    as(second).queryParam("status", "PENDING").get("/v1/blocklist-imports").then().statusCode(200);
    as(second)
        .contentType("application/json")
        .body(Map.of("identityNumbers", List.of(number)))
        .post("/v1/blocklist-imports/{id}/approval", importId)
        .then()
        .statusCode(200)
        .body("approved", equalTo(true));
  }

  @Test
  void onlyHealthIsOpenAndEveryCallerKeepsToItsOwn() {
    UUID check = UUID.randomUUID();
    given().get("/actuator/health/readiness").then().statusCode(200).body("status", equalTo("UP"));
    given().get("/actuator/env").then().statusCode(401);
    given().get("/v1/checks/{id}", check).then().statusCode(401);
    as(token("COMPLIANCE")).get("/v1/checks/{id}", check).then().statusCode(403);
    as(token("RISK")).get("/v1/checks/{id}", check).then().statusCode(404);
    as(token("RISK")).post("/v1/dead-letter-replays").then().statusCode(403);
  }

  @Test
  void replayOfTheOperatorIsAuditedThroughTheRelay() {
    as(token("OPERATOR")).post("/v1/dead-letter-replays").then().statusCode(202);

    await()
        .atMost(Duration.ofSeconds(90))
        .untilAsserted(() ->
            assertThat(published("screening.audit-recorded.v1"))
                .anyMatch(event -> event.contains("dead-letters-replayed")));
  }

  private static String setting(String name) {
    String value = System.getenv("SCREENING_E2E_" + name);
    if (value == null) {
      throw new IllegalStateException("SCREENING_E2E_" + name + " is not set");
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

  private static List<String> published(String topic) {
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
    settings.put(ConsumerConfig.GROUP_ID_CONFIG, "e2e-" + UUID.randomUUID());
    settings.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    try (var consumer =
        new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
      consumer.subscribe(List.of(topic));
      List<String> found = new ArrayList<>();
      for (int round = 0; round < 10; round++) {
        consumer.poll(Duration.ofSeconds(1)).forEach(record -> found.add(record.value()));
      }
      return found;
    }
  }
}
