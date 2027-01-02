package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Real signed tokens against the running service: the customer's and those of Keycloak. */
@ExtendWith(OutputCaptureExtension.class)
class SecurityIT extends Stack {
  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlers;

  private int status(String token, String path) {
    return api().get(path, token).status();
  }

  private int retry(String token) {
    return api().post(path(UUID.randomUUID(), "retries"), token, "").status();
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void callersWithValidTokensAreServed() {
    UUID application = draft();

    assertThat(status(customer(application), path(application, ""))).isEqualTo(200);
    assertThat(retry(operator())).isEqualTo(404);
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void requestWithoutTokenIsRefused() {
    UUID application = UUID.randomUUID();

    assertThat(api().get(path(application, ""), null).status()).isEqualTo(401);
    assertThat(api().keyed(path(application, "submissions"), null, "k", "").status())
        .isEqualTo(401);
    assertThat(api().post("/v1/phone-verifications", null, "{}").status()).isEqualTo(401);
    assertThat(api().post("/v1/dead-letter-replays", null, "").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void tokenSignedByAnotherKeyIsRefused() {
    UUID application = UUID.randomUUID();

    assertThat(status(Settings.ISSUER.forgedStep(application), path(application, "")))
        .isEqualTo(401);
    assertThat(retry(Settings.ISSUER.forged("bff"))).isEqualTo(401);
    assertThat(status("not-a-token", path(application, ""))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void expiredOrLongLivedTokensAreRefused() {
    UUID application = UUID.randomUUID();
    String status = path(application, "");

    assertThat(status(Settings.ISSUER.expiredStep(application), status)).isEqualTo(401);
    assertThat(status(Settings.ISSUER.longLivedStep(application), status)).isEqualTo(401);
    assertThat(retry(Settings.ISSUER.expired("bff"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  @Tag("AUTHN-06")
  void anotherIssuerAudienceOrAlgorithmIsRefused() {
    UUID application = UUID.randomUUID();
    String status = path(application, "");

    assertThat(status(Settings.ISSUER.stepFor(application, "audit"), status)).isEqualTo(401);
    assertThat(status(Settings.ISSUER.stepWithoutApplication(), status)).isEqualTo(401);
    // A Keycloak token is no step token, and a step token is no Keycloak token.
    assertThat(status(bff(), status)).isEqualTo(401);
    assertThat(retry(customer(application))).isEqualTo(401);
    assertThat(retry(Settings.ISSUER.from("https://other.test/realms/kbi", "bff"))).isEqualTo(401);
    assertThat(retry(Settings.ISSUER.forAudience("audit", "bff"))).isEqualTo(401);
    assertThat(retry(Settings.ISSUER.symmetric("bff"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-01")
  @Tag("AUTHZ-02")
  @Tag("AUTHZ-005")
  @Tag("AUTHZ-06")
  void callerWithoutTheRightOperationIsForbidden() {
    String starting = startBody(UUID.randomUUID(), DEVICE, false);

    var refused = api().keyed("/v1/applications", Settings.ISSUER.service("review"), "k", starting);
    assertThat(refused.status()).isEqualTo(403);
    assertThat(Contracts.problems("openapi.yaml", "Problem", refused.json())).isEmpty();
    // A person, even an operator, is not the BFF, and the BFF is no operator.
    assertThat(api().keyed("/v1/applications", operator(), "k", starting).status()).isEqualTo(403);
    assertThat(retry(bff())).isEqualTo(403);
    assertThat(api().post("/v1/dead-letter-replays", bff(), "").status()).isEqualTo(403);
    assertThat(retry(Settings.ISSUER.person("auditor-1", "auditor"))).isEqualTo(403);
  }

  @Test
  @Tag("AUTHZ-004")
  @Tag("AUTHZ-03")
  @Tag("AUTHZ-04")
  void tokenOfOneApplicationDoesNotOpenAnother() {
    UUID mine = draft();
    UUID theirs = draft();

    assertThat(status(customer(mine), path(theirs, ""))).isEqualTo(404);
    assertThat(api().keyed(path(theirs, "cancellations"), customer(mine), "k", "").status())
        .isEqualTo(404);
    assertThat(status(theirs)).isEqualTo("DRAFT");
  }

  @Test
  @Tag("AUTHZ-004")
  @Tag("AUTHZ-03")
  void recoveryTokenFindsNoApplication() {
    UUID application = draft();
    String recovery = Settings.ISSUER.recovery(UUID.randomUUID());

    assertThat(status(recovery, path(application, ""))).isEqualTo(404);
    assertThat(api().keyed(path(application, "cancellations"), recovery, "k", "").status())
        .isEqualTo(404);
    assertThat(status(application)).isEqualTo("DRAFT");
  }

  @Test
  @Tag("CONFIG-07")
  @Tag("CONFIG-01")
  @Tag("CONFIG-02")
  @Tag("CONFIG-08")
  @Tag("AUTHZ-08")
  void anythingWithoutRuleIsDenied() {
    for (String path :
        List.of(
            "/v1/unknown",
            "/v1/applications",
            "/v1/applications/" + UUID.randomUUID() + "/other",
            "/actuator",
            "/actuator/env",
            "/error",
            "/v3/api-docs",
            "/swagger-ui/index.html")) {
      assertThat(status(null, path)).as(path).isEqualTo(401);
      assertThat(status(bff(), path)).as(path).isEqualTo(403);
    }
  }

  @Test
  @Tag("ARCH-SEC-07")
  void everyOperationRefusesUnknownCallersAndMissingTokens() {
    String stranger = Settings.ISSUER.service("unknown-client");

    var operations =
        handlers.getHandlerMethods().keySet().stream()
            .filter(info -> info.getPatternValues().stream().anyMatch(p -> p.startsWith("/v1/")))
            .toList();

    assertThat(operations).hasSize(16);
    for (var operation : operations) {
      String path =
          operation
              .getPatternValues()
              .iterator()
              .next()
              .replace("{applicationId}", UUID.randomUUID().toString())
              .replace("{verificationId}", UUID.randomUUID().toString());
      String method = operation.getMethodsCondition().getMethods().iterator().next().name();
      assertThat(api().send(method, path, stranger, null, "").status())
          .as(method + " " + path)
          .isIn(401, 403);
      assertThat(api().send(method, path, null, null, "").status())
          .as(method + " " + path)
          .isEqualTo(401);
    }
  }

  @Test
  @Tag("AUTHZ-006")
  void healthIsPublic() {
    assertThat(api().get("/actuator/health/liveness", null).status()).isEqualTo(200);
    assertThat(api().get("/actuator/health", null).body()).doesNotContain("components");
  }

  @Test
  @Tag("CONFIG-03")
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  void thereIsNoOtherOriginNoSessionAndNoCookie() throws IOException, InterruptedException {
    UUID application = draft();
    var preflight =
        HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + path(application, "consents")))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "https://attacker.test")
            .header("Access-Control-Request-Method", "POST")
            .build();

    var answer = HttpClient.newHttpClient().send(preflight, HttpResponse.BodyHandlers.discarding());

    assertThat(answer.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    assertThat(api().get(path(application, ""), customer(application)).header("Set-Cookie"))
        .isEmpty();
    assertThat(api().get(path(application, ""), null).header("Set-Cookie")).isEmpty();
  }

  @Test
  @Tag("AUDIT-01")
  @Tag("AUDIT-02")
  @Tag("DATA-02")
  @Tag("OBS-006")
  @Tag("OBS-007")
  void refusalsAreLoggedInEcsWithoutTokensOrData(CapturedOutput output) {
    UUID application = draft();
    String forged = Settings.ISSUER.forgedStep(application);
    String stranger = Settings.ISSUER.service("unknown-client");

    api().get(path(application, ""), forged);
    api().post("/v1/dead-letter-replays", stranger, "");
    api().post("/v1/phone-verifications", bff(), "{\"phoneNumber\":\"+84987654321\"}");
    step(application, "data", "log", "{\"values\":{\"occupation\":\"Secret Occupation\"}}");

    String line =
        output.getOut().lines().filter(l -> l.contains("access denied")).findFirst().orElseThrow();
    var log = Events.JSON.readTree(line);
    assertThat(log.has("@timestamp")).isTrue();
    assertThat(log.path("log").path("level").asString()).isEqualTo("WARN");
    assertThat(log.path("service").path("name").asString()).isEqualTo("onboarding");
    assertThat(line).contains("POST /v1/dead-letter-replays").contains("unknown-client");
    assertThat(output.getOut())
        .contains("authentication failed")
        .doesNotContain(forged)
        .doesNotContain(stranger)
        .doesNotContain("Bearer ey")
        .doesNotContain("Secret Occupation")
        .doesNotContain("84987654321")
        .doesNotContain("owner-password");
  }

  @Test
  @Tag("AUTHN-07")
  void refreshTokenIsNotAnAccessToken() {
    // A refresh token is addressed to the issuer, even when signed with a published key.
    String refresh = Settings.ISSUER.forAudience(Issuer.NAME, "bff");

    assertThat(
            api()
                .post("/v1/phone-verifications", refresh, "{\"phoneNumber\":\"+84912345678\"}")
                .status())
        .isEqualTo(401);
  }

  @Test
  @Tag("AUDIT-04")
  @Tag("AUDIT-05")
  void sensitiveStepsAreAuditedByTheirActorWithoutTheirValues() {
    UUID application = draft();
    step(application, "data", "data", "{\"values\":{\"occupation\":\"astronaut\"}}");
    passkey(application, "passkey");
    for (String purpose : CONSENTS) {
      consent(application, purpose, purpose);
    }
    step(application, "submissions", "submit", "");
    answerEkyc(application, "PASSED");
    answerScreening(application);
    answerDecision(application, "APPROVE");
    answerSigning(application);
    answer(
        application,
        "PROVISIONING",
        "provisioning.attempts-exhausted.v1",
        Map.of("reasonCodes", List.of("CORE_UNAVAILABLE")));

    assertThat(api().post(path(application, "abandonments"), operator(), "").status())
        .isEqualTo(200);

    var entries = events(application, "onboarding.audit-recorded.v1");
    assertThat(entries).anyMatch(entry -> entry.contains("olive"));
    assertThat(entries)
        .noneMatch(entry ->
            entry.contains("astronaut") || entry.contains("attestation") || entry.contains("eyJ"));
  }
}
