package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Who may call what. */
@ExtendWith(OutputCaptureExtension.class)
class SecurityIT extends Stack {
  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlers;

  private static final String SEND = "/v1/phone-verifications";

  private int send(String token) {
    return api().post(SEND, token, numberBody(newNumber())).status();
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void callersWithValidTokensAreServed() {
    assertThat(send(onboarding())).isEqualTo(201);
    assertThat(challenge(applicant().application()).status()).isEqualTo(201);
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void requestWithoutTokenIsRefused() {
    assertThat(send(null)).isEqualTo(401);
    assertThat(api().post("/v1/dead-letter-replays", null, "").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void tokenSignedByAnotherKeyIsRefused() {
    assertThat(send(Settings.ISSUER.forged("onboarding"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void expiredTokenIsRefused() {
    assertThat(send(Settings.ISSUER.expired("onboarding"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  @Tag("AUTHN-06")
  @Tag("AUTHN-07")
  void anotherIssuerAudienceAlgorithmOrRefreshTokenIsRefused() {
    assertThat(send(Settings.ISSUER.from("https://elsewhere.example", "onboarding")))
        .isEqualTo(401);
    assertThat(send(Settings.ISSUER.forAudience("application", "onboarding"))).isEqualTo(401);
    // A refresh token is addressed to the issuer, even when signed with a published key.
    assertThat(send(Settings.ISSUER.forAudience(Issuer.NAME, "onboarding"))).isEqualTo(401);
    assertThat(send(Settings.ISSUER.symmetric("onboarding"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-01")
  @Tag("AUTHZ-02")
  @Tag("AUTHZ-005")
  @Tag("AUTHZ-06")
  @Tag("AUTHZ-004")
  @Tag("AUTHZ-03")
  @Tag("AUTHZ-04")
  void callerOfAnotherPartOfTheApiIsForbidden() {
    Applicant applicant = applicant();

    assertThat(send(bff())).isEqualTo(403);
    assertThat(send(operator())).isEqualTo(403);
    assertThat(api().post(path(applicant.application(), "challenges"), onboarding(), "").status())
        .isEqualTo(403);
    assertThat(api().get(path(applicant.application(), "contact"), bff()).status()).isEqualTo(403);
    assertThat(api().get(path(applicant.application(), "phone-owner-check"), bff()).status())
        .isEqualTo(403);
    assertThat(api().post("/v1/dead-letter-replays", onboarding(), "").status()).isEqualTo(403);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-004")
  void onlySupportSuspendsByNumberAndOnlyTheBffActsForTheCustomer() {
    String number = newNumber();
    String body = "{\"phoneNumber\":\"" + number + "\",\"reasonCode\":\"LOST_DEVICE\"}";
    for (String token :
        List.of(bff(), onboarding(), operator(), Settings.ISSUER.person("rita", "reviewer"))) {
      assertThat(api().post("/v1/support-suspensions", token, body).status()).isEqualTo(403);
    }
    for (String token : List.of(onboarding(), support(), operator())) {
      assertThat(suspendOwn(UUID.randomUUID(), "key-1", token).status()).isEqualTo(403);
      assertThat(api().post("/v1/recovery-verifications", token, numberBody(number)).status())
          .isEqualTo(403);
    }
    assertThat(
            api()
                .post(path(UUID.randomUUID(), "authentication-challenges"), onboarding(), "")
                .status())
        .isEqualTo(403);
  }

  /** No role ends a suspension or activates a credential: there is no such operation (AC-004). */
  @Test
  @Tag("CONFIG-07")
  @Tag("AUTHZ-08")
  void noOperationEndsSuspension() {
    assertThat(
            api()
                .send("DELETE", "/v1/support-suspensions", support(), null, "application/json")
                .status())
        .isIn(403, 405);
    assertThat(
            api()
                .send("DELETE", "/v1/credential-suspensions", support(), null, "application/json")
                .status())
        .isIn(403, 405);
    var operations =
        handlers.getHandlerMethods().keySet().stream()
            .filter(
                info -> info.getPatternValues().stream().anyMatch(p -> p.contains("suspension")))
            .map(info -> info.getMethodsCondition().getMethods().iterator().next().name())
            .toList();
    assertThat(operations).containsExactly("POST", "POST");
  }

  @Test
  @Tag("CONFIG-07")
  @Tag("CONFIG-01")
  @Tag("CONFIG-02")
  @Tag("CONFIG-08")
  @Tag("AUTHZ-08")
  void anythingWithoutRuleIsDenied() {
    assertThat(api().get("/v1/unknown", onboarding()).status()).isEqualTo(403);
    assertThat(api().get("/actuator/env", operator()).status()).isEqualTo(403);
    assertThat(api().send("DELETE", SEND, onboarding(), null, "application/json").status())
        .isIn(403, 405);
  }

  @Test
  @Tag("ARCH-SEC-07")
  void everyOperationButTheKeysRefusesUnknownCallersAndMissingTokens() {
    String stranger = Settings.ISSUER.service("unknown-client");
    var operations =
        handlers.getHandlerMethods().keySet().stream()
            .filter(info -> info.getPatternValues().stream().anyMatch(p -> p.startsWith("/v1/")))
            .filter(info -> !info.getPatternValues().contains("/v1/keys"))
            .toList();

    assertThat(operations).hasSize(31);
    for (var operation : operations) {
      String path =
          operation
              .getPatternValues()
              .iterator()
              .next()
              .replace("{applicationId}", UUID.randomUUID().toString())
              .replace("{verificationId}", UUID.randomUUID().toString())
              .replace("{recoveryId}", UUID.randomUUID().toString());
      String method = operation.getMethodsCondition().getMethods().iterator().next().name();
      assertThat(api().send(method, path, stranger, null, "application/json").status())
          .as(method + " " + path)
          .isIn(401, 403);
      assertThat(api().send(method, path, null, null, "application/json").status())
          .as(method + " " + path)
          .isEqualTo(401);
    }
  }

  @Test
  @Tag("AUTHZ-006")
  void healthAndTheKeysArePublic() {
    assertThat(api().get("/actuator/health/liveness", null).status()).isEqualTo(200);
    assertThat(api().get("/v1/keys", null).status()).isEqualTo(200);
  }

  @Test
  @Tag("CONFIG-03")
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  void thereIsNoOtherOriginNoSessionAndNoCookie() throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + SEND))
            .header("Authorization", "Bearer " + onboarding())
            .header("Origin", "https://evil.example")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(numberBody(newNumber())))
            .build();

    try (var client = HttpClient.newHttpClient()) {
      var answer = client.send(request, HttpResponse.BodyHandlers.ofString());

      assertThat(answer.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
      assertThat(answer.headers().firstValue("Set-Cookie")).isEmpty();
      assertThat(answer.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    }
  }

  @Test
  @Tag("AUDIT-01")
  @Tag("AUDIT-02")
  @Tag("DATA-02")
  @Tag("OBS-006")
  @Tag("OBS-007")
  void refusalsAndCodesAreLoggedInEcsWithoutTokensOrData(CapturedOutput output) {
    String number = newNumber();
    String forged = Settings.ISSUER.forged("onboarding");
    String stranger = Settings.ISSUER.service("unknown-client");

    send(forged);
    api().post("/v1/dead-letter-replays", stranger, "");
    sendCode(number);
    String code = codeSentTo(number, 1);

    assertThat(output.getAll())
        .contains("authentication failed")
        .contains("access denied")
        .contains("\"service\":{\"name\":\"identity\"")
        .doesNotContain(forged)
        .doesNotContain(stranger)
        .doesNotContain(number)
        .doesNotContain("code\":\"" + code);
  }

  @Test
  @Tag("AUDIT-04")
  @Tag("AUDIT-05")
  @Tag("DATA-01")
  void theStoreAndTheAuditHoldNoNumberCodeOrKeyInClear() {
    Applicant applicant = registered();

    var stored =
        owner()
            .sql(
                "select coalesce(string_agg(t::text, ' '), '') from (select phone_cipher::text"
                    + " from subject union all select number_hash from phone_verification union"
                    + " all select phone_cipher from phone_verification union all select payload"
                    + " from outbox_event) t")
            .query(String.class)
            .single();

    assertThat(stored).doesNotContain(applicant.number()).doesNotContain("001099000001");
    assertThat(audited(applicant.application()))
        .containsExactly("device-bound", "passkey-registered");
    assertThat(events(applicant.application(), "identity.audit-recorded.v1"))
        .allMatch(event -> event.contains("\"actor\":\"identity\""));
  }
}
