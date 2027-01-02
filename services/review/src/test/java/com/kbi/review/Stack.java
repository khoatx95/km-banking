package com.kbi.review;

import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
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
    classes = com.kbi.review.bootstrap.ReviewApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String REQUESTED = "onboarding.review-requested.v1";
  static final String STATUS = "onboarding.status-changed.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";
  static final String DECIDED = "review.case-decided.v1";

  /** Data group 13 of the applicant's card. */
  static final String PERSONAL =
      "{\"identityNumber\":\"001090000001\",\"fullName\":\"NGUYEN VAN TEST\","
          + "\"dateOfBirth\":\"1990-01-01\"}";

  static final String CHIP =
      "{\"dataGroups\":{\"13\":\""
          + Base64.getEncoder().encodeToString(PERSONAL.getBytes(StandardCharsets.UTF_8))
          + "\"}}";

  static final String RECOVERY_REQUESTED = "identity.recovery-review-requested.v1";
  static final String RECOVERY_STATUS = "identity.recovery-status-changed.v1";
  static final String RECOVERY_DECIDED = "review.recovery-decided.v1";

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  /** An application with what the other services hold about it. */
  record Applicant(UUID application, UUID decision, List<Others.File> files) {
    UUID chip() {
      return files.getFirst().fileId();
    }

    UUID selfie() {
      return files.getLast().fileId();
    }
  }

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("review").forEach((name, value) -> registry.add(name, () -> value));
  }

  static Others others() {
    return Settings.OTHERS;
  }

  Api api() {
    return new Api(port);
  }

  static String reviewer(String name) {
    return Settings.ISSUER.person(name, "reviewer");
  }

  static String rita() {
    return reviewer("rita");
  }

  static String minh() {
    return reviewer("minh");
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("review");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "review", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/review?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  /** An applicant sent to people because the face was not a sure match. */
  static Applicant applicant() {
    return applicant("face-uncertain");
  }

  static Applicant applicant(String... riskReasons) {
    UUID application = UUID.randomUUID();
    List<String> hits =
        List.of(riskReasons).contains("screening-match")
            ? List.of("screening-watchlist")
            : List.of();
    UUID decision =
        others()
            .decision(
                application,
                List.of(riskReasons),
                others().ekyc(application),
                others().screening(application, hits));
    return new Applicant(application, decision, others().applicantFiles(application, CHIP));
  }

  static Map<String, Object> request(Applicant applicant, UUID commandId) {
    return request(applicant.application(), commandId, applicant.decision());
  }

  static Map<String, Object> request(UUID application, UUID commandId, @Nullable UUID decisionId) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", commandId.toString());
    if (decisionId != null) {
      data.put("decisionId", decisionId.toString());
    }
    return Events.envelope("onboarding", "review-requested", nextSequence(), application, data);
  }

  /** Sends the applicant to review and returns the ID of the case. */
  String open(Applicant applicant) {
    publish(REQUESTED, request(applicant, UUID.randomUUID()));
    return caseOf(applicant.application());
  }

  static String caseOf(UUID application) {
    return owner()
        .sql("select case_id from review_case where application_id = :id")
        .param("id", application)
        .query(UUID.class)
        .single()
        .toString();
  }

  Api.Answer claim(String caseId, String token) {
    return api().post("/v1/cases/" + caseId + "/assignment", token, "");
  }

  Api.Answer propose(String caseId, String token, String outcome, String reason) {
    return api()
        .post(
            "/v1/cases/" + caseId + "/proposal",
            token,
            "{\"outcome\":\"" + outcome + "\",\"reason\":\"" + reason + "\"}");
  }

  Api.Answer confirm(String caseId, String token, boolean agreed) {
    return api()
        .post("/v1/cases/" + caseId + "/confirmation", token, "{\"agreed\":" + agreed + "}");
  }

  /** Lets two reviewers approve the case and returns the data of the published result. */
  JsonNode approve(String caseId, UUID application) {
    claim(caseId, rita());
    propose(caseId, rita(), "APPROVE", "identity-confirmed");
    claim(caseId, minh());
    confirm(caseId, minh(), true);
    return result(application);
  }

  /** The data of the newest result published for the application. */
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
    return events(application, "review.audit-recorded.v1").stream()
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
