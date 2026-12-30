package com.kbi.risk;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.LinkedHashMap;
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
    classes = com.kbi.risk.bootstrap.RiskApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String REQUESTED = "onboarding.decision-requested.v1";
  static final String STATUS = "onboarding.status-changed.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";
  static final String DECIDED = "risk.decision-made.v1";

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  /** An application with the checks that the other services hold about it. */
  record Applicant(UUID application, UUID ekycCheck, UUID screeningCheck) {}

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("risk").forEach((name, value) -> registry.add(name, () -> value));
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

  static String review() {
    return Settings.ISSUER.service("review");
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("risk");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(new DriverManagerDataSource(url(database), "risk", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/risk?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  /** An applicant about whom nothing is wrong. */
  static Applicant applicant() {
    return applicant(Others.Ekyc.passed(), "MATCH");
  }

  static Applicant applicant(Others.Ekyc ekyc) {
    return applicant(ekyc, "MATCH");
  }

  static Applicant applicant(Others.Ekyc ekyc, String simOwner, String... screeningCodes) {
    UUID application = UUID.randomUUID();
    others().owners.put(application.toString(), simOwner);
    return new Applicant(
        application,
        others().ekyc(application, ekyc),
        others().screening(application, screeningCodes));
  }

  static Map<String, Object> request(Applicant applicant, UUID commandId) {
    return request(
        applicant.application(),
        commandId,
        Map.of(
            "ekycCheckId", applicant.ekycCheck().toString(),
            "screeningCheckId", applicant.screeningCheck().toString()));
  }

  static Map<String, Object> request(UUID application, UUID commandId, Map<String, String> checks) {
    Map<String, Object> data = new LinkedHashMap<>(checks);
    data.put("commandId", commandId.toString());
    return Events.envelope("onboarding", "decision-requested", nextSequence(), application, data);
  }

  /** Decides about the applicant and returns the data of the published decision. */
  JsonNode decide(Applicant applicant) {
    publish(REQUESTED, request(applicant, UUID.randomUUID()));
    return result(applicant.application());
  }

  /** The data of the newest decision published for the application. */
  JsonNode result(UUID application) {
    return Events.JSON.readTree(events(application, DECIDED).getLast()).get("data");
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
    return events(application, "risk.audit-recorded.v1").stream()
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
