package com.kbi.provisioning;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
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
    classes = com.kbi.provisioning.bootstrap.ProvisioningApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String REQUESTED = "onboarding.provisioning-requested.v1";
  static final String CLOSURE = "onboarding.closure-requested.v1";
  static final String STATUS = "onboarding.status-changed.v1";
  static final String DECIDED = "risk.decision-made.v1";
  static final String REVIEWED = "review.case-decided.v1";
  static final String SIGNED = "document.terms-signed.v1";
  static final String VOIDED = "document.terms-voided.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";
  static final String CREATED_TOPIC = "provisioning.account-created.v1";
  static final String EXHAUSTED_TOPIC = "provisioning.attempts-exhausted.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String DIGEST = "a".repeat(64);

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  /**
   * An application with what the other services hold about it.
   *
   * @param application the application
   * @param decision the decision of the rules
   * @param identityNumber the identity number on its card
   */
  record Applicant(UUID application, UUID decision, String identityNumber) {}

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("provisioning").forEach((name, value) -> registry.add(name, () -> value));
  }

  static Others others() {
    return Settings.OTHERS;
  }

  Api api() {
    return new Api(port);
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("provisioning");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "provisioning", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/provisioning?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  /** A new applicant whose data application holds. */
  static Applicant newcomer() {
    String number = "001%09d".formatted(ThreadLocalRandom.current().nextInt(1_000_000_000));
    var applicant = new Applicant(UUID.randomUUID(), UUID.randomUUID(), number);
    others().customer(applicant.application(), number);
    return applicant;
  }

  /** An applicant whom the rules approved and who signed the terms. */
  Applicant approved() {
    Applicant applicant = newcomer();
    publish(DECIDED, decision(applicant, "APPROVE"));
    publish(SIGNED, signed(applicant, DIGEST));
    return applicant;
  }

  static Map<String, Object> decision(Applicant applicant, String outcome) {
    return Events.envelope(
        "risk",
        "decision-made",
        nextSequence(),
        applicant.application(),
        Map.of(
            "commandId",
            UUID.randomUUID().toString(),
            "decisionId",
            applicant.decision().toString(),
            "outcome",
            outcome));
  }

  static Map<String, Object> reviewed(Applicant applicant, String outcome) {
    return Events.envelope(
        "review",
        "case-decided",
        nextSequence(),
        applicant.application(),
        Map.of("commandId", UUID.randomUUID().toString(), "outcome", outcome));
  }

  static Map<String, Object> signed(Applicant applicant, String digest) {
    return Events.envelope(
        "document",
        "terms-signed",
        nextSequence(),
        applicant.application(),
        Map.of("commandId", UUID.randomUUID().toString(), "termsDigest", digest));
  }

  static Map<String, Object> voided(Applicant applicant) {
    return Events.envelope(
        "document",
        "terms-voided",
        nextSequence(),
        applicant.application(),
        Map.of("commandId", UUID.randomUUID().toString()));
  }

  /** The provisioning command with everything in order. */
  static Map<String, Object> request(Applicant applicant, UUID commandId) {
    return request(applicant, commandId, DIGEST, Instant.now());
  }

  static Map<String, Object> request(
      Applicant applicant, UUID commandId, String digest, Instant screenedAt) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", commandId.toString());
    data.put("decisionId", applicant.decision().toString());
    data.put("termsDigest", digest);
    data.put("screeningCheckId", UUID.randomUUID().toString());
    data.put("screenedAt", screenedAt.toString());
    return Events.envelope(
        "onboarding", "provisioning-requested", nextSequence(), applicant.application(), data);
  }

  static Map<String, Object> closure(UUID application, UUID commandId) {
    return Events.envelope(
        "onboarding",
        "closure-requested",
        nextSequence(),
        application,
        Map.of("commandId", commandId.toString()));
  }

  /** Delivers the command and returns its ID. */
  UUID provision(Applicant applicant) {
    UUID command = UUID.randomUUID();
    deliver(applicant, command);
    return command;
  }

  /** Delivers the command again, as onboarding does, after any waiting time has passed. */
  void deliver(Applicant applicant, UUID command) {
    letWaitingEnd(applicant.application());
    publish(REQUESTED, request(applicant, command));
  }

  static void letWaitingEnd(UUID application) {
    owner()
        .sql("update provisioning_request set cooling_until = null where application_id = :id")
        .param("id", application)
        .update();
  }

  static String state(UUID application) {
    return owner()
        .sql("select state from provisioning_request where application_id = :id")
        .param("id", application)
        .query(String.class)
        .single();
  }

  /** How each try of the application ended, in their order. */
  static List<String> tries(UUID application) {
    return owner()
        .sql(
            "select coalesce(outcome, 'running') from provisioning_attempt where application_id ="
                + " :id order by attempt_number")
        .param("id", application)
        .query(String.class)
        .list();
  }

  /** The data of the newest event of the topic for the application. */
  JsonNode newest(UUID application, String topic) {
    return Events.JSON.readTree(events(application, topic).getLast()).get("data");
  }

  static Map<String, Object> statusChanged(UUID application, String status, long sequence) {
    return Events.envelope(
        "onboarding",
        "status-changed",
        sequence,
        application,
        Map.of("status", status, "decisionMade", false));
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

  /** Waits until the event was processed and no try of its application still runs. */
  void processed(Map<String, Object> event) {
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() ->
            owner()
                    .sql(
                        "select count(*) from inbox_event i where event_id = :id and not exists"
                            + " (select 1 from provisioning_request r where r.application_id ="
                            + " cast(:application as uuid) and r.held_until > now())")
                    .param("id", UUID.fromString((String) event.get("id")))
                    .param("application", event.get("applicationid"))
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
    return events(application, "provisioning.audit-recorded.v1").stream()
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
