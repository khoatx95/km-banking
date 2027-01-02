package com.kbi.ekyc;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/** The running service on the real containers; one context for the tests that extend this. */
@SpringBootTest(
    classes = com.kbi.ekyc.bootstrap.EkycApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String REQUESTED = "onboarding.ekyc-requested.v1";
  static final String STATUS = "onboarding.status-changed.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";
  static final String COMPLETED = "ekyc.check-completed.v1";

  static final String RECOVERY_REQUESTED = "identity.recovery-check-requested.v1";
  static final String RECOVERY_STATUS = "identity.recovery-status-changed.v1";
  static final String RECOVERY_CHECKED = "ekyc.recovery-checked.v1";

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  /** An application whose captures the document service holds. */
  record Applicant(UUID application) {}

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("ekyc").forEach((name, value) -> registry.add(name, () -> value));
  }

  static Others others() {
    return Settings.OTHERS;
  }

  Api api() {
    return new Api(port);
  }

  static String risk() {
    return Settings.ISSUER.service("risk");
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("ekyc");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(new DriverManagerDataSource(url(database), "ekyc", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/ekyc?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  /** An applicant who captured everything and consented to the national identity system. */
  static Applicant applicant() {
    return applicant(Others.chip());
  }

  static Applicant applicant(String chip) {
    return applicant(new Others.Capture(chip, true, Others.ALL_KINDS));
  }

  static Applicant applicant(Others.Capture capture) {
    UUID application = UUID.randomUUID();
    others().captures.put(application.toString(), capture);
    return new Applicant(application);
  }

  static Map<String, Object> request(UUID application, UUID commandId) {
    return Events.envelope(
        "onboarding",
        "ekyc-requested",
        nextSequence(),
        application,
        Map.of("commandId", commandId.toString()));
  }

  /** Checks the application and returns the data of the published result. */
  JsonNode check(UUID application) {
    publish(REQUESTED, request(application, UUID.randomUUID()));
    return result(application);
  }

  /** The data of the newest result published for the application. */
  JsonNode result(UUID application) {
    return Events.JSON.readTree(events(application, COMPLETED).getLast()).get("data");
  }

  static List<String> reasons(JsonNode result) {
    return result.get("reasonCodes").valueStream().map(JsonNode::asString).toList();
  }

  static Map<String, Object> statusChanged(UUID application, String status, long sequence) {
    return Events.envelope(
        "onboarding",
        "status-changed",
        sequence,
        application,
        Map.of("status", status, "decisionMade", false));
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

  static long nextSequence() {
    return SEQUENCE.incrementAndGet();
  }

  /** Publishes the event and waits until it was processed. */
  void publish(String topic, Map<String, Object> event) {
    Events.publish(topic, event);
    processed(event);
  }

  void processed(Map<String, Object> event) {
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() ->
            owner()
                    .sql("select count(*) from inbox_event where event_id = :id")
                    .param("id", UUID.fromString((String) event.get("id")))
                    .query(Long.class)
                    .single()
                == 1);
  }

  static long rows(String table, UUID application) {
    return owner()
        .sql("select count(*) from " + table + " where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  /** The actions of the audit events written for the application, in their order. */
  List<String> audited(UUID application) {
    return events(application, "ekyc.audit-recorded.v1").stream()
        .map(event -> Events.JSON.readTree(event).get("data").get("action").asString())
        .toList();
  }

  /** The events written for the application on the topic, in their order. */
  List<String> events(UUID application, String topic) {
    return owner()
        .sql(
            "select payload from outbox_event where message_key = :key and topic = :topic order by"
                + " created_at, sequence_number")
        .param("key", application.toString())
        .param("topic", topic)
        .query(String.class)
        .list();
  }
}
