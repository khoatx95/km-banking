package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The REST interface and its contract. */
class ApiIT extends Stack {
  private static void conforms(String schema, Api.Answer answer) {
    assertThat(Contracts.problems("openapi.yaml", schema, answer.json())).isEmpty();
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  void requestsAndAnswersFollowTheContract() {
    final UUID subject = UUID.randomUUID();
    var sent = api().post("/v1/phone-verifications", bff(), "{\"phoneNumber\":\"+84912345678\"}");
    assertThat(sent.status()).isEqualTo(201);
    conforms("CodeSent", sent);
    String attempts =
        "/v1/phone-verifications/" + sent.json().get("verificationId").asString() + "/attempts";
    assertThat(api().post(attempts, bff(), "{\"code\":\"123456\"}").status()).isEqualTo(204);

    var started = start(subject, DEVICE, false, "contract");
    assertThat(started.status()).isEqualTo(201);
    conforms("Application", started);
    UUID application = UUID.fromString(started.json().get("applicationId").asString());

    var status = api().get(path(application, ""), customer(application));
    assertThat(status.status()).isEqualTo(200);
    conforms("Application", status);
    assertThat(status.json().get("nextAction").asString()).isEqualTo("GIVE_CONSENT");
    var options = step(application, "passkey-options", "unused", "");
    assertThat(options.status()).isEqualTo(200);
    assertThat(options.json().get("challenge").asString()).isNotEmpty();
    var data = step(application, "data", "data", "{\"values\":{\"occupation\":\"teacher\"}}");
    assertThat(data.status()).isEqualTo(200);
    conforms("Application", data);
  }

  @Test
  @Tag("API-002")
  @Tag("API-010")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-007")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-05")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    UUID application = draft();
    List<Api.Answer> refused =
        List.of(
            step(
                application,
                "consents",
                "k1",
                "{\"purpose\":\"MARKETING\",\"textVersion\":\"v1\"}"),
            step(application, "consents", "k2", "{\"textVersion\":\"v1\"}"),
            step(application, "consents", "not a key", "{}"),
            api()
                .post(
                    path(application, "consents"),
                    customer(application),
                    "{\"purpose\":\"BIOMETRIC\",\"textVersion\":\"v1\"}"),
            step(application, "data", "k3", "{\"values\":{}}"),
            api().post("/v1/phone-verifications", bff(), "{\"phoneNumber\":\"0912345678\"}"),
            api()
                .post(
                    "/v1/phone-verifications", bff(), "{\"phoneNumber\":\"+84912345678\",\"x\":1}"),
            api().keyed("/v1/applications", bff(), "k4", "{\"deviceKey\":\"short\"}"),
            api().get("/v1/applications/not-a-uuid", customer(application)));

    for (Api.Answer answer : refused) {
      assertThat(answer.status()).as(answer.body()).isIn(400, 404);
      assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
      conforms("Problem", answer);
      assertThat(answer.body()).doesNotContain("Exception").doesNotContain("com.kbi");
    }
    // Only the start is remembered, under the subject; no refused step left a key.
    assertThat(
            owner()
                .sql("select count(*) from step_request where scope_id = :id")
                .param("id", application)
                .query(Long.class)
                .single())
        .isZero();
  }

  @Test
  @Tag("API-003")
  void anUnknownApplicationIsNotFound() {
    UUID unknown = UUID.randomUUID();

    assertThat(api().get(path(unknown, ""), customer(unknown)).status()).isEqualTo(404);
    assertThat(api().post(path(unknown, "retries"), operator(), "").status()).isEqualTo(404);
    assertThat(step(unknown, "cancellations", "k", "").status()).isEqualTo(404);
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-02")
  void bodiesOfTheWrongTypeOrSizeAreRefused() {
    UUID application = draft();
    var wrong =
        api()
            .send(
                "POST",
                path(application, "consents"),
                customer(application),
                "purpose=BIOMETRIC",
                "application/x-www-form-urlencoded");
    var large =
        step(application, "data", "large", "{\"values\":{\"a\":\"" + "x".repeat(20_000) + "\"}}");

    assertThat(wrong.status()).isIn(400, 415);
    assertThat(large.status()).isEqualTo(413);
  }

  @Test
  @Tag("API-004")
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  @Tag("ERR-001")
  void repeatedRequestHasOneEffectAndReusedKeyConflicts() {
    UUID application = draft();

    var first = consent(application, "BIOMETRIC", "same");
    var again = consent(application, "BIOMETRIC", "same");
    var other = consent(application, "DATA_PROCESSING", "same");

    assertThat(again.status()).isEqualTo(200);
    assertThat(again.body()).isEqualTo(first.body());
    assertThat(other.status()).isEqualTo(409);
    assertThat(other.json().get("reason").asString()).isEqualTo("KEY_REUSED");
    assertThat(others().received("/" + application + "/consents")).hasSize(1);
  }

  @Test
  void oneApplicationIsOpenForPhoneNumberAndAnotherDeviceMustAsk() {
    UUID subject = UUID.randomUUID();
    var first = start(subject, DEVICE, false, "s1");
    var same = start(subject, DEVICE, false, "s2");
    var other = start(subject, OTHER_DEVICE, false, "s3");

    assertThat(same.status()).isEqualTo(200);
    assertThat(same.json().get("applicationId")).isEqualTo(first.json().get("applicationId"));
    assertThat(other.status()).isEqualTo(409);
    assertThat(other.json().get("reason").asString()).isEqualTo("APPLICATION_OPEN");
    assertThat(other.body()).doesNotContain(first.json().get("applicationId").asString());

    var replaced = start(subject, OTHER_DEVICE, true, "s4");

    assertThat(replaced.status()).isEqualTo(201);
    assertThat(status(UUID.fromString(first.json().get("applicationId").asString())))
        .isEqualTo("CANCELLED");
  }

  @Test
  @Tag("REGR-01")
  void usedPhoneVerificationStartsNoOtherApplication() {
    UUID verification = UUID.randomUUID();
    others().subjects.put(verification.toString(), UUID.randomUUID());
    String first = startBody(verification, DEVICE, false);

    var started = api().keyed("/v1/applications", bff(), "v1", first);
    var again = api().keyed("/v1/applications", bff(), "v2", first);
    var replaced =
        api().keyed("/v1/applications", bff(), "v3", startBody(verification, OTHER_DEVICE, true));

    assertThat(started.status()).isEqualTo(201);
    assertThat(again.status()).isEqualTo(200);
    assertThat(replaced.status()).isEqualTo(409);
    assertThat(replaced.json().get("reason").asString()).isEqualTo("PHONE_NOT_VERIFIED");
    assertThat(status(UUID.fromString(started.json().get("applicationId").asString())))
        .isEqualTo("DRAFT");
  }

  @Test
  void wrongExpiredAndUnknownCodesAndVerificationsAreRefused() {
    String attempts = "/v1/phone-verifications/" + UUID.randomUUID() + "/attempts";

    assertThat(api().post(attempts, bff(), "{\"code\":\"000000\"}").status()).isEqualTo(422);
    assertThat(api().post(attempts, bff(), "{\"code\":\"111111\"}").status()).isEqualTo(410);
    var unverified =
        api().keyed("/v1/applications", bff(), "u", startBody(UUID.randomUUID(), DEVICE, false));
    assertThat(unverified.status()).isEqualTo(409);
    assertThat(unverified.json().get("reason").asString()).isEqualTo("PHONE_NOT_VERIFIED");
  }

  @Test
  @Tag("IDEM-003")
  @Tag("CON-002")
  void startsAtTheSameTimeLeaveOneApplication() {
    UUID subject = UUID.randomUUID();
    var starts = new ArrayList<CompletableFuture<Api.Answer>>();
    for (int request = 0; request < 6; request++) {
      starts.add(CompletableFuture.supplyAsync(() -> start(subject, DEVICE, false, "at-once")));
    }

    var answers = starts.stream().map(CompletableFuture::join).toList();

    // The database keeps one open application; a request that lost the race may be asked again.
    assertThat(answers).allMatch(answer -> answer.status() < 300 || answer.status() == 503);
    assertThat(answers).anyMatch(answer -> answer.status() == 201);
    assertThat(
            owner()
                .sql("select count(*) from application_workflow where subject_id = :subject")
                .param("subject", subject)
                .query(Long.class)
                .single())
        .isEqualTo(1);
    assertThat(start(subject, DEVICE, false, "at-once").status()).isEqualTo(200);
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-003")
  @Tag("CON-007")
  void stepsAtTheSameTimeKeepEveryConsent() {
    UUID application = draft();
    var steps = new ArrayList<CompletableFuture<Api.Answer>>();
    for (String purpose : CONSENTS) {
      steps.add(CompletableFuture.supplyAsync(() -> consent(application, purpose, purpose)));
    }
    steps.add(CompletableFuture.supplyAsync(() -> passkey(application, "pk")));

    steps.forEach(step -> assertThat(step.join().status()).isEqualTo(200));

    var view = api().get(path(application, ""), customer(application)).json();
    assertThat(view.get("nextAction").asString()).isEqualTo("CAPTURE_AND_SUBMIT");
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-010")
  @Tag("DB-012")
  @Tag("CONS-001")
  void theStoredApplicationHoldsWhatHappenedAndWhen() {
    UUID application = completed();

    var row =
        owner()
            .sql(
                "select status, consents, passkey_registered, decision_made, created_at <="
                    + " updated_at as ordered, created_by, ekyc_check_id is not null as ekyc,"
                    + " screening_check_id is not null as screening, screened_at is not null as"
                    + " screened, signed_terms_digest from application_workflow where"
                    + " application_id = :id")
            .param("id", application)
            .query()
            .singleRow();
    assertThat(row.values())
        .containsExactly(
            "COMPLETED",
            "BIOMETRIC,DATA_PROCESSING,IDENTITY_DOCUMENT,NATIONAL_ID_DATA",
            true,
            true,
            true,
            "customer",
            true,
            true,
            true,
            Settings.TERMS_DIGEST);
    assertThat(rows("workflow_transition", application)).isEqualTo(6);
    assertThat(rows("retention_state", application)).isEqualTo(1);
  }

  @Test
  @Tag("INPUT-06")
  @Tag("INPUT-09")
  @Tag("INPUT-12")
  void injectionTraversalAndMalformedBodiesChangeNothing() {
    UUID application = draft();
    String sql = "'; drop table application_workflow; --";

    var injected =
        step(application, "data", "sql", "{\"values\":{\"occupation\":\"" + sql + "\"}}");
    var number = api().post("/v1/phone-verifications", bff(), "{\"phoneNumber\":\"" + sql + "\"}");
    var traversal = api().get("/v1/applications/..%2F..%2Factuator%2Fenv", customer(application));
    var verification =
        api()
            .post(
                "/v1/phone-verifications/..%2F..%2Ftoken/attempts", bff(), "{\"code\":\"123456\"}");
    var broken = step(application, "consents", "broken", "{\"purpose\":");

    // A value is only passed on to the owner of the data; it is never read as SQL.
    assertThat(injected.status()).isEqualTo(200);
    assertThat(number.status()).isEqualTo(400);
    assertThat(traversal.status()).isIn(400, 401, 404);
    assertThat(verification.status()).isIn(400, 401, 404);
    assertThat(broken.status()).isEqualTo(400);
    assertThat(broken.header("Content-Type")).startsWith("application/problem+json");
    assertThat(status(application)).isEqualTo("DRAFT");
  }
}
