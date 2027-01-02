package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.integration.bootstrap.IntegrationApplication;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The running service on the real containers; one context for the tests that extend this. */
@SpringBootTest(
    classes = IntegrationApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("integration").forEach((name, value) -> registry.add(name, () -> value));
  }

  Api api() {
    return new Api(port);
  }

  /** One operation with the data of an example request, and the service that may call it. */
  record Example(String path, String caller, String simulated, @Nullable String data) {
    String body(UUID application, String reference) {
      return body(application, reference, data);
    }

    static String body(UUID application, String reference, @Nullable String data) {
      return "{\"applicationId\":\""
          + application
          + "\",\"reference\":\""
          + reference
          + "\""
          + (data == null ? "" : ",\"data\":" + data)
          + "}";
    }
  }

  /** A synthetic security object that names the hash of one data group (DEC-047). */
  static final String SECURITY_OBJECT =
      "eyJoYXNoQWxnb3JpdGhtIjoiU0hBLTI1NiIsImRhdGFHcm91cHMiOnsiMTMi"
          + "OiIwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAw"
          + "MDAwMDAwMDAwMDAwMDAwMDAwMDAwIn19";

  static final Example CHIP =
      new Example(
          "/v1/national-id/chip-verifications",
          "ekyc",
          "national-id/verify-chip",
          "{\"documentNumber\":\"001090000001\",\"securityObject\":\"" + SECURITY_OBJECT + "\"}");
  static final Example IDENTITY =
      new Example(
          "/v1/national-id/identity-data",
          "ekyc",
          "national-id/read-identity",
          "{\"identityNumber\":\"001090000001\",\"consentReference\":\"consent-1\"}");
  static final Example SEARCH =
      new Example(
          "/v1/watchlist/searches",
          "screening",
          "watchlist/search",
          "{\"fullName\":\"Nguyen Van A\",\"dateOfBirth\":\"1990-01-01\",\"nationality\":\"VN\"}");
  static final Example SIM =
      new Example(
          "/v1/telco/sim-owner-checks",
          "identity",
          "telco/sim-owner",
          "{\"phoneNumber\":\"+84900000001\",\"identityNumber\":\"001090000001\","
              + "\"fullName\":\"Nguyen Van A\"}");
  static final Example SMS =
      new Example(
          "/v1/telco/sms",
          "identity",
          "telco/sms",
          "{\"phoneNumber\":\"+84900000001\",\"text\":\"Your code is 123456\"}");
  static final Example PUSH =
      new Example(
          "/v1/push/messages",
          "notification",
          "push/send",
          "{\"deviceToken\":\"device-1\",\"title\":\"kbi\",\"body\":\"Approved\"}");
  static final Example EMAIL =
      new Example(
          "/v1/email/messages",
          "notification",
          "email/send",
          "{\"to\":\"a.nguyen@example.invalid\",\"subject\":\"Account\",\"body\":\"Approved\"}");
  static final Example FIND_CUSTOMER =
      new Example(
          "/v1/core-banking/customer-searches",
          "screening",
          "core-banking/find-customer",
          "{\"identityNumber\":\"001090000001\"}");
  static final Example FIND_REFERENCE =
      new Example(
          "/v1/core-banking/reference-searches",
          "provisioning",
          "core-banking/find-by-reference",
          null);
  static final Example CUSTOMER =
      new Example(
          "/v1/core-banking/customers",
          "provisioning",
          "core-banking/create-customer",
          "{\"fullName\":\"Nguyen Van A\",\"dateOfBirth\":\"1990-01-01\","
              + "\"identityNumber\":\"001090000001\",\"address\":\"1 Example Street\"}");
  static final Example ACCOUNT =
      new Example(
          "/v1/core-banking/accounts",
          "provisioning",
          "core-banking/create-account",
          "{\"customerReference\":\"CUST-1\",\"product\":\"CURRENT\"}");
  static final Example CLOSURE =
      new Example(
          "/v1/core-banking/closures",
          "provisioning",
          "core-banking/close",
          "{\"customerReference\":\"CUST-1\",\"accountReference\":\"ACC-1\"}");
  static final Example SIGNING =
      new Example(
          "/v1/e-signature/signings",
          "document",
          "e-signature/start-signing",
          "{\"digest\":\"" + "0123456789abcdef".repeat(4) + "\",\"signerName\":\"Nguyen Van A\"}");
  static final Example EXTRACT =
      new Example("/v1/ekyc-vendor/text-extractions", "ekyc", "ekyc-vendor/extract-text", null);
  static final Example MATCH =
      new Example("/v1/ekyc-vendor/face-matches", "ekyc", "ekyc-vendor/match-faces", null);
  static final Example ATTACK =
      new Example("/v1/ekyc-vendor/attack-detections", "ekyc", "ekyc-vendor/detect-attack", null);

  static String grants(String... names) {
    StringBuilder grants = new StringBuilder("{\"grants\":[");
    for (String name : names) {
      grants.append('"').append("grant-").append(name).append('-').append(UUID.randomUUID());
      grants.append("\",");
    }
    grants.setLength(grants.length() - 1);
    return grants.append("]}").toString();
  }

  static String token(String client) {
    return Settings.ISSUER.service(client);
  }

  /** Performs the operation for the application with its usual caller. */
  Api.Answer call(Example example, UUID application, String reference) {
    return api()
        .post(example.path(), token(example.caller()), example.body(application, reference));
  }

  Api.Answer call(Example example, UUID application, String reference, String data) {
    return api()
        .post(example.path(), token(example.caller()), Example.body(application, reference, data));
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("integration");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "integration", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/integration?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  static List<String> outbox(String database, String topic, UUID application) {
    return owner(database)
        .sql(
            "select payload from outbox_event where message_key = :key and topic = :topic"
                + " order by sequence_number")
        .param("key", application.toString())
        .param("topic", topic)
        .query(String.class)
        .list();
  }

  List<String> outbox(UUID application) {
    return outbox("integration", "integration.audit-recorded.v1", application);
  }

  /** The actions and outcomes of the audit events written for the application, in order. */
  List<String> audited(UUID application) {
    return outbox(application).stream()
        .map(event -> Events.JSON.readTree(event).get("data"))
        .map(data -> data.get("action").asString() + " " + data.get("outcome").asString())
        .toList();
  }

  long rows(String table, UUID application) {
    return owner()
        .sql("select count(*) from " + table + " where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  static long nextSequence() {
    return SEQUENCE.incrementAndGet();
  }

  static Map<String, Object> status(
      UUID application, long sequence, String status, boolean decided, @Nullable String time) {
    var event =
        Events.envelope(
            "onboarding",
            "status-changed",
            sequence,
            application,
            Map.of("status", status, "decisionMade", decided));
    if (time != null) {
      event.put("time", time);
    }
    return event;
  }

  static Map<String, Object> closed(UUID application, String closedOn) {
    return Events.envelope(
        "provisioning",
        "account-closed",
        nextSequence(),
        application,
        Map.of("closedOn", closedOn));
  }

  static Map<String, Object> hold(UUID application, long sequence, String change) {
    return Events.envelope(
        "audit",
        "legal-hold-changed",
        sequence,
        application,
        Map.of(
            "requestId",
            UUID.randomUUID().toString(),
            "change",
            change,
            "changedAt",
            "2026-01-01T00:00:00Z"));
  }

  static final String STATUS_TOPIC = "onboarding.status-changed.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";

  /** Waits until the event with this ID has been processed. */
  void processed(Map<String, Object> event) {
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() ->
            owner()
                    .sql("select count(*) from inbox_event where event_id = :id")
                    .param("id", UUID.fromString((String) event.get("id")))
                    .query(Long.class)
                    .single()
                == 1);
  }

  void publish(String topic, Map<String, Object> event) {
    Events.publish(topic, event);
    processed(event);
  }

  /** An application with one operation, whose period ended long ago. */
  UUID ended() {
    UUID application = UUID.randomUUID();
    assertThat(call(SEARCH, application, "ended-" + application).status()).isEqualTo(200);
    publish(
        STATUS_TOPIC,
        status(application, nextSequence(), "REJECTED", true, "2019-01-01T00:00:00Z"));
    return application;
  }

  /** The signature of a callback, as a provider makes it. */
  static String sign(String key, String timestamp, String body) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(
          new SecretKeySpec(key.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
      return java.util.HexFormat.of()
          .formatHex(
              mac.doFinal(
                  (timestamp + "." + body).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    } catch (java.security.GeneralSecurityException failed) {
      throw new IllegalStateException(failed);
    }
  }
}
