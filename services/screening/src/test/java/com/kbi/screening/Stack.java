package com.kbi.screening;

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
    classes = com.kbi.screening.bootstrap.ScreeningApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String REQUESTED = "onboarding.screening-requested.v1";
  static final String STATUS = "onboarding.status-changed.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";
  static final String COMPLETED = "screening.check-completed.v1";

  private static final AtomicLong SEQUENCE = new AtomicLong();
  private static final AtomicLong NUMBERS = new AtomicLong(1_000_000_000);

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  /** An application whose data the application service answers with. */
  record Applicant(UUID application, String number) {}

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("screening").forEach((name, value) -> registry.add(name, () -> value));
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

  static String compliance(String person) {
    return Settings.ISSUER.person(person, "compliance");
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("screening");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "screening", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/screening?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  static String newNumber() {
    return String.format("%012d", NUMBERS.incrementAndGet());
  }

  static Applicant applicant() {
    return applicant("NGUYEN VAN A", newNumber());
  }

  static Applicant applicant(String name, String number) {
    UUID application = UUID.randomUUID();
    others().data.put(application.toString(), Others.applicant(name, number));
    return new Applicant(application, number);
  }

  static Map<String, Object> request(UUID application, UUID commandId) {
    return Events.envelope(
        "onboarding",
        "screening-requested",
        nextSequence(),
        application,
        Map.of("commandId", commandId.toString()));
  }

  /** Screens the application and returns the data of the published result. */
  JsonNode screen(UUID application) {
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
    return events(application, "screening.audit-recorded.v1").stream()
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

  /** Proposes the whole blocklist and returns the ID of the import. */
  UUID proposed(String person, String... numbers) {
    var answer = propose(compliance(person), numbers);
    if (answer.status() != 200) {
      throw new IllegalStateException(answer.body());
    }
    return UUID.fromString(answer.json().get("importId").asString());
  }

  Api.Answer propose(String token, String... numbers) {
    return put(token, UUID.randomUUID(), numbers);
  }

  Api.Answer put(String token, UUID importId, String... numbers) {
    return api()
        .send(
            "PUT",
            "/v1/blocklist-imports/" + importId,
            token,
            Events.JSON.writeValueAsString(Map.of("identityNumbers", List.of(numbers))),
            "application/json");
  }

  /** Approves with the approver's own copy of the numbers. */
  Api.Answer approve(String token, UUID importId, String... copy) {
    return api()
        .post(
            "/v1/blocklist-imports/" + importId + "/approval",
            token,
            Events.JSON.writeValueAsString(Map.of("identityNumbers", List.of(copy))));
  }
}
