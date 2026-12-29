package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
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
    classes = com.kbi.document.bootstrap.DocumentApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String SIGNING = "onboarding.signing-requested.v1";
  static final String VOIDING = "onboarding.terms-void-requested.v1";
  static final String ANSWERED = "integration.e-signature-completed.v1";
  static final String STATUS = "onboarding.status-changed.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";
  static final String SIGNED = "document.terms-signed.v1";
  static final String VOIDED = "document.terms-voided.v1";

  /** The terms that the service ships for the local stack and for tests. */
  static final String TERMS = "local-1";

  static final String TERMS_DIGEST =
      "93cc6847e8460e3a8dc84813cbc932342d448e2d3dfc81961cff546805a615b3";

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("document").forEach((name, value) -> registry.add(name, () -> value));
  }

  static Others others() {
    return Settings.OTHERS;
  }

  Api api() {
    return new Api(port);
  }

  static String ekyc() {
    return Settings.ISSUER.service("ekyc");
  }

  static String review() {
    return Settings.ISSUER.service("review");
  }

  static String integration() {
    return Settings.ISSUER.service("integration");
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  static String customer(UUID application) {
    return Settings.ISSUER.step(application);
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("document");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "document", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/document?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  /** An application that consented to everything and whose data names the applicant. */
  static UUID applicant() {
    UUID application = UUID.randomUUID();
    others().consents.put(application.toString(), List.of("IDENTITY_DOCUMENT", "BIOMETRIC"));
    others().data.put(application.toString(), Others.applicant("NGUYEN VAN A"));
    return application;
  }

  /** A small image that no other test has: JPEG start followed by random text. */
  static byte[] jpeg() {
    byte[] rest = UUID.randomUUID().toString().getBytes(StandardCharsets.US_ASCII);
    byte[] image = new byte[3 + rest.length];
    image[0] = (byte) 0xFF;
    image[1] = (byte) 0xD8;
    image[2] = (byte) 0xFF;
    System.arraycopy(rest, 0, image, 3, rest.length);
    return image;
  }

  static String path(UUID application, UUID file, String kind) {
    return "/v1/applications/" + application + "/files/" + file + "?kind=" + kind;
  }

  Api.Answer upload(UUID application, UUID file, String kind, byte[] content) {
    return api()
        .upload(path(application, file, kind), customer(application), "image/jpeg", content);
  }

  /** Uploads a new image of the kind and returns the ID of the file. */
  UUID stored(UUID application, String kind, byte[] content) {
    UUID file = UUID.randomUUID();
    var answer = upload(application, file, kind, content);
    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    return file;
  }

  Api.Answer askGrant(String token, UUID application, UUID file, String reader) {
    return api()
        .post(
            "/v1/read-grants",
            token,
            Events.JSON.writeValueAsString(
                Map.of(
                    "applicationId",
                    application,
                    "fileId",
                    file,
                    "reader",
                    reader,
                    "purpose",
                    "test-read")));
  }

  String grant(String token, UUID application, UUID file, String reader) {
    var answer = askGrant(token, application, file, reader);
    assertThat(answer.status()).as(answer.body()).isEqualTo(201);
    return answer.json().get("grant").asString();
  }

  static String content(String grant) {
    return "/v1/read-grants/" + grant + "/content";
  }

  static Map<String, Object> signing(UUID application, UUID command, String digest) {
    return Events.envelope(
        "onboarding",
        "signing-requested",
        nextSequence(),
        application,
        Map.of("commandId", command.toString(), "termsVersion", TERMS, "termsDigest", digest));
  }

  static Map<String, Object> answered(UUID application, UUID operation, String outcome) {
    return Events.envelope(
        "integration",
        "e-signature-completed",
        nextSequence(),
        application,
        Map.of("operationId", operation.toString(), "outcome", outcome, "reasonCodes", List.of()));
  }

  static Map<String, Object> voiding(UUID application, UUID command) {
    return Events.envelope(
        "onboarding",
        "terms-void-requested",
        nextSequence(),
        application,
        Map.of("commandId", command.toString()));
  }

  /** Asks for the signing and returns the operation that integration started for the command. */
  UUID started(UUID application, UUID command) {
    publish(SIGNING, signing(application, command, TERMS_DIGEST));
    return others().signings.get(command.toString());
  }

  String signingState(UUID application, UUID command) {
    return owner()
        .sql(
            "select signing_state from signing where application_id = :application and command_id ="
                + " :command")
        .param("application", application)
        .param("command", command)
        .query(String.class)
        .single();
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

  /** Where the object store holds the file. */
  static String objectOf(UUID file) {
    return owner()
        .sql("select object_key from stored_file where file_id = :file")
        .param("file", file)
        .query(String.class)
        .single();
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
    return events(application, "document.audit-recorded.v1").stream()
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

  /** The data of the newest event of the application on the topic. */
  JsonNode newest(UUID application, String topic) {
    return Events.JSON.readTree(events(application, topic).getLast()).get("data");
  }
}
