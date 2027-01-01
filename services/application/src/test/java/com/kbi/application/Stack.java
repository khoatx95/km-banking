package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.application.bootstrap.CustomerApplication;
import java.time.Duration;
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

/** The running service on the real containers; one context for the tests that extend this. */
@SpringBootTest(
    classes = CustomerApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String PROCESSING = "DATA_PROCESSING";
  static final String DOCUMENT = "IDENTITY_DOCUMENT";
  static final String CUSTOMER_VALUES =
      "{\"fullName\":\"Nguyen Van A\",\"email\":\"a.nguyen@example.invalid\"}";

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("application").forEach((name, value) -> registry.add(name, () -> value));
  }

  Api api() {
    return new Api(port);
  }

  static String onboarding() {
    return Settings.ISSUER.service("onboarding");
  }

  static String ekyc() {
    return Settings.ISSUER.service("ekyc");
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("application");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "application", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/application?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  static String path(UUID application, String resource) {
    return "/v1/applications/" + application + "/" + resource;
  }

  static String consentBody(String purpose, String version) {
    return "{\"purpose\":\"" + purpose + "\",\"textVersion\":\"" + version + "\"}";
  }

  static String changeBody(String source, String values) {
    return "{\"source\":\"" + source + "\",\"values\":" + values + "}";
  }

  Api.Answer consent(UUID application, String purpose, String key) {
    return api()
        .keyed(path(application, "consents"), onboarding(), key, consentBody(purpose, "v1"));
  }

  Api.Answer change(String token, UUID application, String source, String values, String key) {
    return api().keyed(path(application, "data-versions"), token, key, changeBody(source, values));
  }

  Api.Answer data(UUID application) {
    return api().get(path(application, "data"), onboarding());
  }

  /** A new application with both consents. */
  UUID consented() {
    UUID application = UUID.randomUUID();
    assertThat(consent(application, PROCESSING, "consent-p").status()).isEqualTo(201);
    assertThat(consent(application, DOCUMENT, "consent-d").status()).isEqualTo(201);
    return application;
  }

  /** A new application with consents and one version written by the customer. */
  UUID withData() {
    UUID application = consented();
    assertThat(change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "data-1").status())
        .isEqualTo(201);
    return application;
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
    return outbox(application).stream()
        .map(event -> Events.JSON.readTree(event).get("data").get("action").asString())
        .toList();
  }

  List<String> outbox(UUID application) {
    return owner()
        .sql(
            "select payload from outbox_event where message_key = :key and topic ="
                + " 'application.audit-recorded.v1' order by sequence_number")
        .param("key", application.toString())
        .query(String.class)
        .list();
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

  /** An application whose period ended long ago. */
  UUID ended() {
    UUID application = withData();
    publish(
        STATUS_TOPIC,
        status(application, nextSequence(), "REJECTED", true, "2019-01-01T00:00:00Z"));
    return application;
  }
}
