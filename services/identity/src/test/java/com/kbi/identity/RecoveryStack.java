package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** What a new and an old device do in a recovery, and what ekyc and review answer. */
abstract class RecoveryStack extends Stack {
  static final String CHECKED = "ekyc.recovery-checked.v1";
  static final String DECIDED = "review.recovery-decided.v1";
  static final String RECOVERY_STATUS = "identity.recovery-status-changed.v1";
  static final String CHECK_REQUESTED = "identity.recovery-check-requested.v1";
  static final String REVIEW_REQUESTED = "identity.recovery-review-requested.v1";
  static final String REPLACED = "identity.credentials-replaced.v1";

  /** A recovery from the new phone, with the token of its steps. */
  record Recovering(UUID id, Applicant applicant, Phone phone, String token) {
    UUID application() {
      return applicant.application();
    }
  }

  static String one(UUID recovery, String resource) {
    return "/v1/recoveries/" + recovery + "/" + resource;
  }

  Api.Answer start(UUID verification, String key, Phone phone) {
    return api()
        .keyed(
            "/v1/recoveries",
            bff(),
            key,
            "{\"verificationId\":\""
                + verification
                + "\",\"deviceKey\":\""
                + phone.deviceKey()
                + "\"}");
  }

  String recoveryToken(UUID recovery, Phone phone) {
    var challenge = api().post(one(recovery, "challenges"), bff(), "").json();
    var answer =
        api()
            .post(
                one(recovery, "tokens"),
                bff(),
                "{\"challengeId\":\""
                    + challenge.get("challengeId").asString()
                    + "\",\"signature\":\""
                    + phone.sign(challenge.get("challenge").asString())
                    + "\"}");
    assertThat(answer.status()).as(answer.body()).isEqualTo(201);
    return answer.json().get("token").asString();
  }

  Recovering started(Applicant applicant, Phone phone) {
    var answer = start(recoveryVerified(applicant.number()), key(), phone);
    assertThat(answer.status()).as(answer.body()).isEqualTo(201);
    UUID id = UUID.fromString(answer.json().get("recoveryId").asString());
    return new Recovering(id, applicant, phone, recoveryToken(id, phone));
  }

  static String key() {
    return UUID.randomUUID().toString();
  }

  Api.Answer step(Recovering recovery, String resource, String key, String body) {
    return api().keyed(one(recovery.id(), resource), recovery.token(), key, body);
  }

  Api.Answer status(Recovering recovery) {
    return api().get(one(recovery.id(), "status"), recovery.token());
  }

  Api.Answer passkey(Recovering recovery, String key) {
    var options = api().post(one(recovery.id(), "passkey-options"), recovery.token(), "");
    assertThat(options.status()).as(options.body()).isEqualTo(200);
    String credential =
        recovery
            .phone()
            .register(options.json().get("challenge").asString(), Settings.ORIGIN, true);
    return step(recovery, "passkeys", key, credential);
  }

  Api.Answer consent(Recovering recovery, String key) {
    return step(recovery, "consents", key, "{\"textVersion\":\"recovery-1\"}");
  }

  /** The passkey and the consent, and then the submission. */
  void submit(Recovering recovery) {
    assertThat(passkey(recovery, key()).status()).isEqualTo(204);
    assertThat(consent(recovery, key()).status()).isEqualTo(200);
    var submitted = step(recovery, "submission", key(), "");
    assertThat(submitted.status()).as(submitted.body()).isEqualTo(200);
  }

  /** The data of the newest event of the recovery's application on the topic. */
  JsonNode newest(Recovering recovery, String topic) {
    List<String> published = events(recovery.application(), topic);
    assertThat(published).as(topic).isNotEmpty();
    return Events.JSON.readTree(published.getLast()).get("data");
  }

  /** What ekyc answers to the newest command. */
  void checked(Recovering recovery, String outcome) {
    publish(
        CHECKED,
        Events.envelope(
            "ekyc",
            "recovery-checked",
            nextSequence(),
            recovery.application(),
            Map.of(
                "commandId",
                newest(recovery, CHECK_REQUESTED).get("commandId").asString(),
                "recoveryId",
                recovery.id().toString(),
                "outcome",
                outcome,
                "checkId",
                UUID.randomUUID().toString())));
  }

  /** What two people decide about the newest case. */
  void decided(Recovering recovery, String outcome) {
    publish(
        DECIDED,
        Events.envelope(
            "review",
            "recovery-decided",
            nextSequence(),
            recovery.application(),
            Map.of(
                "commandId",
                newest(recovery, REVIEW_REQUESTED).get("commandId").asString(),
                "recoveryId",
                recovery.id().toString(),
                "outcome",
                outcome,
                "reasonCodes",
                List.of("verified"))));
  }

  static String statusOf(UUID recovery) {
    return owner()
        .sql("select status from recovery where recovery_id = :id")
        .param("id", recovery)
        .query(String.class)
        .single();
  }

  static void awaitStatus(Recovering recovery, String status) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(statusOf(recovery.id())).isEqualTo(status));
  }

  /** Lets the time of a timer pass. */
  static void elapse(UUID recovery, String timer) {
    int changed =
        owner()
            .sql(
                "update recovery_timer set due_at = now() - interval '1 second' where recovery_id"
                    + " = :id and kind = :kind")
            .param("id", recovery)
            .param("kind", timer)
            .update();
    assertThat(changed).as(timer).isOne();
  }

  /** The wait begins with the accepted message, which notification reports (DEC-048 pending). */
  static void startWait(UUID recovery) {
    owner()
        .sql(
            "insert into recovery_timer (recovery_id, kind, due_at) values (:id, 'REPLACEMENT',"
                + " now() - interval '1 second')")
        .param("id", recovery)
        .update();
  }

  /** The device keys and the passkeys that work for the application. */
  static long activeCredentials(UUID application) {
    return owner()
        .sql(
            "select (select count(*) from device_binding where application_id = :id and not"
                + " disabled) + (select count(*) from credential where application_id = :id and"
                + " state = 'ACTIVE')")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  static String deviceKeyOf(UUID application) {
    return owner()
        .sql("select device_key from device_binding where application_id = :id")
        .param("id", application)
        .query(String.class)
        .single();
  }

  /** Whether the old device's key still gets a step token. */
  int oldDeviceToken(Applicant applicant) {
    var challenge = challenge(applicant.application());
    if (challenge.status() != 201 && challenge.status() != 200) {
      return challenge.status();
    }
    var json = challenge.json();
    return stepToken(
            applicant.application(),
            json.get("challengeId").asString(),
            applicant.phone().sign(json.get("challenge").asString()))
        .status();
  }
}
