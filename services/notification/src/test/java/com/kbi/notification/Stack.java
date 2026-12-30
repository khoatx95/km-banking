package com.kbi.notification;

import static org.awaitility.Awaitility.await;

import com.kbi.notification.application.port.in.DispatchUseCase;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The running service on the real containers; one context for the tests that extend this. */
@SpringBootTest(
    classes = com.kbi.notification.bootstrap.NotificationApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String STATUS = "onboarding.status-changed.v1";
  static final String ACCOUNT_CLOSED = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";
  static final String SENT_TOPIC = "notification.message-sent.v1";
  static final String PUSH = "/v1/push/messages";
  static final String SMS = "/v1/telco/sms";
  static final String EMAIL = "/v1/email/messages";

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;
  @Autowired DispatchUseCase dispatcher;
  @Autowired CircuitBreakerRegistry breakers;

  /** A breaker that a test opened does not stay open for the next one. */
  @BeforeEach
  void closeBreakers() {
    breakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
  }

  /**
   * An application with the contacts that the other services hold.
   *
   * @param application the application
   * @param phone its verified number
   * @param email its email address
   */
  record Applicant(UUID application, String phone, String email) {}

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("notification").forEach((name, value) -> registry.add(name, () -> value));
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

  static String step(UUID application) {
    return Settings.ISSUER.step(application);
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("notification");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "notification", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/notification?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  /** A new applicant with a number and an email address. */
  static Applicant applicant() {
    int number = ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
    var applicant =
        new Applicant(UUID.randomUUID(), "+849" + number, "test" + number + "@example.invalid");
    others().phones.put(applicant.application().toString(), applicant.phone());
    others().emails.put(applicant.application().toString(), applicant.email());
    return applicant;
  }

  static Map<String, Object> statusChanged(UUID application, String status, long sequence) {
    return Events.envelope(
        "onboarding",
        "status-changed",
        sequence,
        application,
        Map.of("status", status, "decisionMade", false));
  }

  static Map<String, Object> accountClosed(UUID application) {
    return Events.envelope(
        "provisioning",
        "account-closed",
        nextSequence(),
        application,
        Map.of("commandId", UUID.randomUUID().toString(), "closedOn", "2026-01-01"));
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

  /** Publishes the status of the application and waits until it was processed. */
  void changes(UUID application, String status) {
    publish(STATUS, statusChanged(application, status, nextSequence()));
  }

  /** Publishes the event and waits until it was processed. */
  void publish(String topic, Map<String, Object> event) {
    Events.publish(topic, event);
    processed(event);
  }

  static void processed(Map<String, Object> event) {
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

  /** Sends everything that is due. */
  void dispatch() {
    while (dispatcher.dispatchDue() > 0) {
      // The next batch.
    }
  }

  /** Lets the waiting time of every planned try of the application pass. */
  static void letDue(UUID application) {
    owner()
        .sql(
            "update delivery_attempt set due_at = now() - interval '1 second' where state = 'DUE'"
                + " and message_id in (select id from message where application_id = :id)")
        .param("id", application)
        .update();
  }

  /** Sends what is due, then lets the pauses pass and sends again, until nothing is planned. */
  void dispatchToTheEnd(UUID application) {
    for (int round = 0; round < 5; round++) {
      letDue(application);
      dispatch();
    }
  }

  static UUID message(UUID application) {
    return owner()
        .sql("select id from message where application_id = :id order by created_at desc limit 1")
        .param("id", application)
        .query(UUID.class)
        .single();
  }

  /** How each try of the channel for the application ended, in their order. */
  static List<String> tries(UUID application, String channel) {
    return owner()
        .sql(
            "select a.state from delivery_attempt a join message m on m.id = a.message_id where"
                + " m.application_id = :id and a.channel = :channel order by m.created_at,"
                + " a.attempt_number")
        .param("id", application)
        .param("channel", channel)
        .query(String.class)
        .list();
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
    return events(application, "notification.audit-recorded.v1").stream()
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
