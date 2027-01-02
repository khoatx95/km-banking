package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as onboarding, the BFF, risk and notification use it. */
class ApiIT extends Stack {
  private static void conforms(String schema, Api.Answer answer) {
    assertThat(Contracts.problems("openapi.yaml", schema, answer.json()))
        .as(answer.body())
        .isEmpty();
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  @Tag("FLOW-001")
  void theJourneyOfOneCustomerFollowsTheContract() {
    String number = newNumber();
    var sent = sendCode(number);
    assertThat(sent.status()).isEqualTo(201);
    conforms("CodeSent", sent);
    UUID verification = verificationId(sent);
    assertThat(attempt(verification, codeSentTo(number, 1)).status()).isEqualTo(204);
    var subject = api().get("/v1/phone-verifications/" + verification, onboarding());
    conforms("Subject", subject);
    Applicant applicant = registered();

    var challenge = challenge(applicant.application());
    assertThat(challenge.status()).isEqualTo(201);
    conforms("Challenge", challenge);
    var token =
        stepToken(
            applicant.application(),
            challenge.json().get("challengeId").asString(),
            applicant.phone().sign(challenge.json().get("challenge").asString()));
    assertThat(token.status()).as(token.body()).isEqualTo(201);
    conforms("StepToken", token);
    var contact =
        api()
            .get(path(applicant.application(), "contact"), Settings.ISSUER.service("notification"));
    conforms("PhoneNumber", contact);
    assertThat(contact.json().get("phoneNumber").asString()).isEqualTo(applicant.number());
    var keys = api().get("/v1/keys", null);
    conforms("KeySet", keys);
    assertThat(keys.body()).doesNotContain("\"d\"");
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
    UUID application = UUID.randomUUID();
    var refused =
        List.of(
            sendCode("0912345678"),
            api().post("/v1/phone-verifications", onboarding(), "{}"),
            api()
                .post(
                    "/v1/phone-verifications",
                    onboarding(),
                    "{\"phoneNumber\":\"+84912345678\",\"verified\":true}"),
            attempt(UUID.randomUUID(), "12345"),
            bind(application, UUID.randomUUID(), "short"),
            stepToken(application, "not-a-uuid", "A".repeat(90)),
            api().get("/v1/phone-verifications/not-a-uuid", onboarding()));

    for (Api.Answer answer : refused) {
      assertThat(answer.status()).as(answer.body()).isEqualTo(400);
      assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
      conforms("Problem", answer);
      assertThat(answer.body()).doesNotContain("Exception").doesNotContain("com.kbi");
    }
  }

  @Test
  @Tag("REGR-01")
  void theConfirmedNumberStopsCountingAfterThirtyMinutes() {
    String number = newNumber();
    UUID verification = verificationId(sendCode(number));
    assertThat(attempt(verification, codeSentTo(number, 1)).status()).isEqualTo(204);
    String path = "/v1/phone-verifications/" + verification;
    assertThat(api().get(path, onboarding()).status()).isEqualTo(200);

    owner()
        .sql(
            "update phone_verification set confirmed_at = now() - interval '31 minutes' where"
                + " verification_id = :id")
        .param("id", verification)
        .update();

    assertThat(api().get(path, onboarding()).status()).isEqualTo(409);
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void whatDoesNotExistIsNotFound() {
    UUID unknown = UUID.randomUUID();

    assertThat(api().get("/v1/phone-verifications/" + unknown, onboarding()).status())
        .isEqualTo(404);
    assertThat(attempt(unknown, "123456").status()).isEqualTo(404);
    assertThat(challenge(unknown).status()).isEqualTo(404);
    assertThat(api().post(path(unknown, "passkey-options"), onboarding(), "").status())
        .isEqualTo(404);
    assertThat(
            api().get(path(unknown, "contact"), Settings.ISSUER.service("notification")).status())
        .isEqualTo(404);
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-02")
  void bodiesOfTheWrongTypeOrSizeAreRefused() {
    var wrong =
        api()
            .send(
                "POST",
                "/v1/phone-verifications",
                onboarding(),
                "phoneNumber=+84912345678",
                "application/x-www-form-urlencoded");
    var large =
        api()
            .post(
                "/v1/phone-verifications",
                onboarding(),
                "{\"phoneNumber\":\"" + "1".repeat(20_000) + "\"}");

    assertThat(wrong.status()).isIn(400, 415);
    assertThat(large.status()).isEqualTo(413);
  }

  @Test
  @Tag("INPUT-06")
  @Tag("INPUT-09")
  @Tag("INPUT-12")
  void injectionTraversalAndMalformedBodiesChangeNothing() {
    String sql = "'; drop table subject; --";
    var number = sendCode(sql);
    var traversal = api().get("/v1/phone-verifications/..%2F..%2Factuator%2Fenv", onboarding());
    var broken = api().post("/v1/phone-verifications", onboarding(), "{\"phoneNumber\":");

    assertThat(number.status()).isEqualTo(400);
    assertThat(traversal.status()).isIn(400, 401, 404);
    assertThat(broken.status()).isEqualTo(400);
    assertThat(owner().sql("select count(*) from subject").query(Long.class).single()).isNotNull();
  }

  @Test
  @Tag("API-004")
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  void repeatedBindingHasOneEffectAndAnotherDeviceConflicts() {
    Applicant applicant = applicant();

    var again = bind(applicant.application(), applicant.subject(), applicant.phone().deviceKey());
    var other = bind(applicant.application(), applicant.subject(), new Phone().deviceKey());
    var stranger = bind(UUID.randomUUID(), UUID.randomUUID(), applicant.phone().deviceKey());

    assertThat(again.status()).isEqualTo(204);
    assertThat(other.status()).isEqualTo(409);
    assertThat(other.json().get("reason").asString()).isEqualTo("DEVICE_CONFLICT");
    assertThat(stranger.status()).isEqualTo(409);
    assertThat(audited(applicant.application())).containsExactly("device-bound");
  }

  @Test
  @Tag("ABUSE-01")
  @Tag("RES-010")
  void oneNumberGetsFiveCodesAnHour() {
    String number = newNumber();
    for (int sent = 0; sent < 5; sent++) {
      assertThat(sendCode(number).status()).isEqualTo(201);
    }

    var sixth = sendCode(number);

    assertThat(sixth.status()).isEqualTo(429);
    assertThat(sixth.json().get("reason").asString()).isEqualTo("TOO_MANY_CODES");
    assertThat(sendCode(newNumber()).status()).isEqualTo(201);
  }

  @Test
  @Tag("ABUSE-05")
  void theLimitHoldsAcrossInstances() {
    var settings = Instances.settings("identity_shared");
    String body = numberBody(newNumber());
    try (var first = Instances.start(settings);
        var second = Instances.start(settings)) {
      var instances = List.of(new Api(Instances.port(first)), new Api(Instances.port(second)));
      for (int sent = 0; sent < 5; sent++) {
        var answer = instances.get(sent % 2).post("/v1/phone-verifications", onboarding(), body);
        assertThat(answer.status()).isEqualTo(201);
      }

      for (Api instance : instances) {
        assertThat(instance.post("/v1/phone-verifications", onboarding(), body).status())
            .isEqualTo(429);
      }
    }
  }

  @Test
  @Tag("CON-002")
  @Tag("IDEM-003")
  void codesAskedAtTheSameTimeKeepTheLimit() {
    String number = newNumber();
    var asked = new ArrayList<CompletableFuture<Api.Answer>>();
    for (int request = 0; request < 9; request++) {
      asked.add(CompletableFuture.supplyAsync(() -> sendCode(number)));
    }

    var statuses = asked.stream().map(request -> request.join().status()).toList();

    assertThat(statuses).filteredOn(status -> status == 201).hasSize(5);
    assertThat(statuses).filteredOn(status -> status == 429).hasSize(4);
  }

  @Test
  void wrongCodesCountAndTheFifthEndsTheCode() {
    String number = newNumber();
    UUID verification = verificationId(sendCode(number));
    String code = codeSentTo(number, 1);
    String wrong = code.equals("000000") ? "000001" : "000000";
    for (int entry = 0; entry < 5; entry++) {
      assertThat(attempt(verification, wrong).status()).isEqualTo(422);
    }

    assertThat(attempt(verification, code).status()).isEqualTo(410);
    assertThat(api().get("/v1/phone-verifications/" + verification, onboarding()).status())
        .isEqualTo(409);
  }

  @Test
  void theSameNumberIsTheSameCustomer() {
    String number = newNumber();

    assertThat(verified(number)).isEqualTo(verified(number));
  }

  @Test
  void challengesAllowOneAttemptByTheBoundDevice() {
    Applicant applicant = applicant();
    var challenge = challenge(applicant.application()).json();
    String id = challenge.get("challengeId").asString();
    String value = challenge.get("challenge").asString();

    var byAnother = stepToken(applicant.application(), id, new Phone().sign(value));
    var after = stepToken(applicant.application(), id, applicant.phone().sign(value));

    assertThat(byAnother.status()).isEqualTo(422);
    assertThat(after.status()).isEqualTo(410);
  }

  @Test
  void passkeysWithoutUserVerificationOrFromAnotherOriginAreRefused() {
    Applicant applicant = applicant();
    var phone = applicant.phone();
    String first = passkeyChallenge(applicant.application());
    var unverified =
        register(applicant.application(), phone.register(first, Settings.ORIGIN, false));
    String second = passkeyChallenge(applicant.application());
    var foreign =
        register(applicant.application(), phone.register(second, "https://evil.example", true));
    var spent = register(applicant.application(), phone.register(second, Settings.ORIGIN, true));
    var garbage = register(applicant.application(), "{\"id\":\"x\"}");

    assertThat(List.of(unverified, foreign, spent, garbage))
        .allMatch(answer -> answer.status() == 422);
    assertThat(rows("credential", applicant.application())).isZero();
  }
}
