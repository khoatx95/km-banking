package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.onboarding.application.port.in.DueWorkUseCase;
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

/** The running service on the real containers; one context for the tests that extend this. */
@SpringBootTest(
    classes = com.kbi.onboarding.bootstrap.OnboardingApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final List<String> CONSENTS =
      List.of("DATA_PROCESSING", "IDENTITY_DOCUMENT", "BIOMETRIC", "NATIONAL_ID_DATA");
  static final String DEVICE = "A".repeat(120);
  static final String OTHER_DEVICE = "B".repeat(120);
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;
  @Autowired DueWorkUseCase dueWork;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("onboarding").forEach((name, value) -> registry.add(name, () -> value));
  }

  static Others others() {
    return Settings.OTHERS;
  }

  Api api() {
    return new Api(port);
  }

  static String bff() {
    return Settings.ISSUER.service("bff");
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  static String customer(UUID application) {
    return Settings.ISSUER.step(application);
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("onboarding");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "onboarding", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/onboarding?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  static String path(UUID application, String resource) {
    return "/v1/applications/" + application + (resource.isEmpty() ? "" : "/" + resource);
  }

  static String startBody(UUID verification, String device, boolean replace) {
    return "{\"phoneVerificationId\":\""
        + verification
        + "\",\"deviceKey\":\""
        + device
        + "\",\"replaceOpenApplication\":"
        + replace
        + "}";
  }

  Api.Answer start(UUID subject, String device, boolean replace, String key) {
    return api()
        .keyed(
            "/v1/applications",
            bff(),
            key,
            startBody(others().verification(subject), device, replace));
  }

  /** A new application in DRAFT. */
  UUID draft() {
    Api.Answer answer = start(UUID.randomUUID(), DEVICE, false, "start-" + UUID.randomUUID());
    assertThat(answer.status()).isEqualTo(201);
    return UUID.fromString(answer.json().get("applicationId").asString());
  }

  Api.Answer step(UUID application, String resource, String key, String body) {
    return api().keyed(path(application, resource), customer(application), key, body);
  }

  Api.Answer consent(UUID application, String purpose, String key) {
    return step(
        application, "consents", key, "{\"purpose\":\"" + purpose + "\",\"textVersion\":\"v1\"}");
  }

  Api.Answer passkey(UUID application, String key) {
    return step(application, "passkeys", key, "{\"id\":\"credential\"}");
  }

  /** A draft with every consent and the passkey. */
  UUID ready() {
    UUID application = draft();
    for (String purpose : CONSENTS) {
      assertThat(consent(application, purpose, "consent-" + purpose).status()).isEqualTo(200);
    }
    assertThat(passkey(application, "passkey-1").status()).isEqualTo(200);
    return application;
  }

  /** An application whose checks have started. */
  UUID submitted() {
    UUID application = ready();
    assertThat(step(application, "submissions", "submit-1", "").status()).isEqualTo(200);
    return application;
  }

  /** The status of the application, as it is stored. */
  String status(UUID application) {
    return owner()
        .sql("select status from application_workflow where application_id = :id")
        .param("id", application)
        .query(String.class)
        .single();
  }

  /** The command ID of the open command of the step. */
  UUID command(UUID application, String step) {
    return owner()
        .sql(
            "select command_id from workflow_command where application_id = :id and step = :step"
                + " and closed_at is null")
        .param("id", application)
        .param("step", step)
        .query(UUID.class)
        .single();
  }

  /** A result event of the service that owns the topic. */
  static Map<String, Object> result(
      String topic, UUID application, UUID command, Map<String, Object> values) {
    int dot = topic.indexOf('.');
    String service = topic.substring(0, dot);
    String name = topic.substring(dot + 1, topic.lastIndexOf('.'));
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", command.toString());
    data.putAll(values);
    return Events.envelope(service, name, SEQUENCE.incrementAndGet(), application, data);
  }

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

  /** Answers the open command of the step. */
  void answer(UUID application, String step, String topic, Map<String, Object> values) {
    publish(topic, result(topic, application, command(application, step), values));
  }

  void answerEkyc(UUID application, String outcome) {
    answer(
        application,
        "EKYC",
        "ekyc.check-completed.v1",
        Map.of("outcome", outcome, "checkId", UUID.randomUUID().toString()));
  }

  void answerScreening(UUID application) {
    answer(
        application,
        "SCREENING",
        "screening.check-completed.v1",
        Map.of("outcome", "CLEAR", "checkId", UUID.randomUUID().toString()));
    answer(
        application, "PHONE_OWNER", "identity.phone-owner-checked.v1", Map.of("outcome", "MATCH"));
  }

  void answerDecision(UUID application, String outcome) {
    answer(
        application,
        "DECISION",
        "risk.decision-made.v1",
        Map.of("outcome", outcome, "decisionId", UUID.randomUUID().toString()));
  }

  void answerSigning(UUID application) {
    answer(
        application,
        "SIGNING",
        "document.terms-signed.v1",
        Map.of("termsDigest", Settings.TERMS_DIGEST));
  }

  /** An application that waits for the risk decision. */
  UUID screened() {
    UUID application = submitted();
    answerEkyc(application, "PASSED");
    answerScreening(application);
    return application;
  }

  /** An application that waits for the account. */
  UUID provisioning() {
    UUID application = screened();
    answerDecision(application, "APPROVE");
    answerSigning(application);
    return application;
  }

  /** An approved application with its account. */
  UUID completed() {
    UUID application = provisioning();
    answer(application, "PROVISIONING", "provisioning.account-created.v1", Map.of());
    return application;
  }

  /** Makes every timer of the application due and applies it. */
  void timePasses(UUID application) {
    owner()
        .sql(
            "update workflow_timer set due_at = now() - interval '1 second' where application_id ="
                + " :id")
        .param("id", application)
        .update();
    dueWork.runDue();
  }

  long rows(String table, UUID application) {
    return owner()
        .sql("select count(*) from " + table + " where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  /** The actions of the audit events written for the application, in their order. */
  List<String> audited(UUID application) {
    return events(application, "onboarding.audit-recorded.v1").stream()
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

  static long nextSequence() {
    return SEQUENCE.incrementAndGet();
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
}
