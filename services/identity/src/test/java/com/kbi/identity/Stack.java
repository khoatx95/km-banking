package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
    classes = com.kbi.identity.bootstrap.IdentityApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final String PHONE_OWNER = "onboarding.phone-owner-requested.v1";
  static final String DISABLE = "onboarding.credential-disable-requested.v1";
  static final String STATUS = "onboarding.status-changed.v1";
  static final String CLOSED_TOPIC = "provisioning.account-closed.v1";
  static final String HOLD_TOPIC = "audit.legal-hold-changed.v1";

  private static final AtomicLong SEQUENCE = new AtomicLong();
  private static final AtomicLong NUMBERS = new AtomicLong(10_000_000);

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  /** A customer whose number is verified and whose application is bound to their phone. */
  record Applicant(UUID application, UUID subject, String number, Phone phone) {}

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("identity").forEach((name, value) -> registry.add(name, () -> value));
  }

  static Others others() {
    return Settings.OTHERS;
  }

  Api api() {
    return new Api(port);
  }

  static String onboarding() {
    return Settings.ISSUER.service("onboarding");
  }

  static String bff() {
    return Settings.ISSUER.service("bff");
  }

  static String operator() {
    return Settings.ISSUER.person("olive", "operator");
  }

  /** The database as its owner: what an administrator could do. */
  static JdbcClient owner() {
    return owner("identity");
  }

  static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(url(database), "identity", "owner-password"));
  }

  static String url(String database) {
    return Containers.POSTGRES.getJdbcUrl().replace("/identity?", "/" + database + "?");
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  static String path(UUID application, String resource) {
    return "/v1/applications/" + application + "/" + resource;
  }

  static String newNumber() {
    return "+849" + NUMBERS.incrementAndGet();
  }

  static String numberBody(String number) {
    return "{\"phoneNumber\":\"" + number + "\"}";
  }

  /** Asks for a code and returns the answer. */
  Api.Answer sendCode(String number) {
    return api().post("/v1/phone-verifications", onboarding(), numberBody(number));
  }

  static UUID verificationId(Api.Answer sent) {
    return UUID.fromString(sent.json().get("verificationId").asString());
  }

  /** The code of the newest message to the number, once it arrives. */
  static String codeSentTo(String number, int messages) {
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> others().messagesTo(number).size() >= messages);
    Matcher code =
        Pattern.compile("KBI: ([0-9]{6})").matcher(others().messagesTo(number).getLast());
    assertThat(code.find()).isTrue();
    return code.group(1);
  }

  Api.Answer attempt(UUID verification, String code) {
    return api()
        .post(
            "/v1/phone-verifications/" + verification + "/attempts",
            onboarding(),
            "{\"code\":\"" + code + "\"}");
  }

  /** The customer of a newly verified number. */
  UUID verified(String number) {
    int before = others().messagesTo(number).size();
    UUID verification = verificationId(sendCode(number));
    assertThat(attempt(verification, codeSentTo(number, before + 1)).status()).isEqualTo(204);
    var subject =
        api().get("/v1/phone-verifications/" + verification, onboarding()).json().get("subjectId");
    return UUID.fromString(subject.asString());
  }

  Api.Answer bind(UUID application, UUID subject, String deviceKey) {
    return api()
        .send(
            "PUT",
            path(application, "device-binding"),
            onboarding(),
            "{\"subjectId\":\"" + subject + "\",\"deviceKey\":\"" + deviceKey + "\"}",
            "application/json");
  }

  Applicant applicant() {
    String number = newNumber();
    UUID subject = verified(number);
    var applicant = new Applicant(UUID.randomUUID(), subject, number, new Phone());
    assertThat(bind(applicant.application(), subject, applicant.phone().deviceKey()).status())
        .isEqualTo(204);
    return applicant;
  }

  Api.Answer challenge(UUID application) {
    return api().post(path(application, "challenges"), bff(), "");
  }

  Api.Answer stepToken(UUID application, String challengeId, String signature) {
    return api()
        .post(
            path(application, "step-tokens"),
            bff(),
            "{\"challengeId\":\"" + challengeId + "\",\"signature\":\"" + signature + "\"}");
  }

  /** The challenge of new creation options. */
  String passkeyChallenge(UUID application) {
    var options = api().post(path(application, "passkey-options"), onboarding(), "");
    assertThat(options.status()).isEqualTo(200);
    return options.json().get("challenge").asString();
  }

  Api.Answer register(UUID application, String credential) {
    return api().post(path(application, "passkeys"), onboarding(), credential);
  }

  /** An applicant with a passkey that is not active yet. */
  Applicant registered() {
    Applicant applicant = applicant();
    String challenge = passkeyChallenge(applicant.application());
    var credential = applicant.phone().register(challenge, Settings.ORIGIN, true);
    assertThat(register(applicant.application(), credential).status()).isEqualTo(204);
    return applicant;
  }

  static String support() {
    return Settings.ISSUER.person("sam", "support");
  }

  /** A customer whose onboarding completed, so that the account is open and the passkey works. */
  Applicant completed() {
    Applicant applicant = registered();
    publish(STATUS, statusChanged(applicant.application(), "COMPLETED", nextSequence()));
    return applicant;
  }

  Api.Answer sendRecoveryCode(String number) {
    return api().post("/v1/recovery-verifications", bff(), numberBody(number));
  }

  Api.Answer recoveryAttempt(UUID verification, String code) {
    return api()
        .post(
            "/v1/recovery-verifications/" + verification + "/attempts",
            bff(),
            "{\"code\":\"" + code + "\"}");
  }

  /** A verification of the number for a suspension or a recovery. */
  UUID recoveryVerified(String number) {
    int before = others().messagesTo(number).size();
    UUID verification = verificationId(sendRecoveryCode(number));
    var code = codeSentTo(number, before + 1);
    assertThat(recoveryAttempt(verification, code).status()).isEqualTo(204);
    return verification;
  }

  Api.Answer suspendOwn(UUID verification, String key) {
    return suspendOwn(verification, key, bff());
  }

  Api.Answer suspendOwn(UUID verification, String key, String token) {
    return api()
        .keyed(
            "/v1/credential-suspensions",
            token,
            key,
            "{\"verificationId\":\"" + verification + "\"}");
  }

  Api.Answer suspendByNumber(String token, String number, String reason) {
    return api()
        .post(
            "/v1/support-suspensions",
            token,
            "{\"phoneNumber\":\"" + number + "\",\"reasonCode\":\"" + reason + "\"}");
  }

  Api.Answer authenticationChallenge(UUID application) {
    return api().post(path(application, "authentication-challenges"), bff(), "");
  }

  Api.Answer authenticate(
      UUID application, String challengeId, String signature, String assertion) {
    return api()
        .post(
            path(application, "authentications"),
            bff(),
            "{\"challengeId\":\""
                + challengeId
                + "\",\"signature\":\""
                + signature
                + "\",\"assertion\":"
                + assertion
                + "}");
  }

  /** The outcome of an authentication that the phone makes over a new challenge. */
  String authentication(UUID application, Phone phone, int counter) {
    var challenge = authenticationChallenge(application).json();
    String value = challenge.get("challenge").asString();
    var answer =
        authenticate(
            application,
            challenge.get("challengeId").asString(),
            phone.sign(value),
            phone.authenticate(value, Settings.ORIGIN, true, counter));
    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    return answer.json().get("outcome").asString();
  }

  static Map<String, Object> command(String name, UUID application, UUID commandId) {
    return Events.envelope(
        "onboarding", name, nextSequence(), application, Map.of("commandId", commandId.toString()));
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

  long rows(String table, UUID application) {
    return owner()
        .sql("select count(*) from " + table + " where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  String credentialState(UUID application) {
    return owner()
        .sql("select state from credential where application_id = :id")
        .param("id", application)
        .query(String.class)
        .single();
  }

  /** The actions of the audit events written for the application, in their order. */
  List<String> audited(UUID application) {
    return events(application, "identity.audit-recorded.v1").stream()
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
