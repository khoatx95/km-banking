package com.kbi.application;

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

/** Real signed tokens against the running service. */
@ExtendWith(OutputCaptureExtension.class)
class SecurityIT extends Stack {
  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlers;

  private String reading(UUID application) {
    return path(application, "consents");
  }

  private int status(String token, String path) {
    return api().get(path, token).status();
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void serviceWithValidTokenIsServed() {
    UUID application = consented();

    assertThat(status(onboarding(), reading(application))).isEqualTo(200);
    assertThat(status(ekyc(), reading(application))).isEqualTo(200);
    assertThat(status(Settings.ISSUER.service("notification"), reading(application)))
        .isEqualTo(200);
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void requestWithoutTokenIsRefused() {
    assertThat(api().get(reading(UUID.randomUUID()), null).status()).isEqualTo(401);
    assertThat(api().keyed(reading(UUID.randomUUID()), null, "k", "{}").status()).isEqualTo(401);
    assertThat(api().post("/v1/dead-letter-replays", null, "").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void tokenSignedByAnotherKeyIsRefused() {
    String path = reading(UUID.randomUUID());

    assertThat(status(Settings.ISSUER.forged("onboarding"), path)).isEqualTo(401);
    assertThat(status("not-a-token", path)).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void anExpiredTokenIsRefused() {
    assertThat(status(Settings.ISSUER.expired("onboarding"), reading(UUID.randomUUID())))
        .isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  void anotherIssuerOrAudienceIsRefused() {
    String path = reading(UUID.randomUUID());

    assertThat(status(Settings.ISSUER.from("https://other.test/realms/kbi", "onboarding"), path))
        .isEqualTo(401);
    assertThat(status(Settings.ISSUER.forAudience("audit", "onboarding"), path)).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-07")
  void refreshTokenIsNotAnAccessToken() {
    // A refresh token is addressed to the issuer, even when signed with a published key.
    assertThat(
            status(
                Settings.ISSUER.forAudience(Issuer.NAME, "onboarding"), reading(UUID.randomUUID())))
        .isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-06")
  void symmetricSigningAlgorithmIsRefused() {
    assertThat(status(Settings.ISSUER.symmetric("onboarding"), reading(UUID.randomUUID())))
        .isEqualTo(401);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-01")
  @Tag("AUTHZ-02")
  @Tag("AUTHZ-04")
  void callerWithoutTheRightOperationIsForbidden() {
    UUID application = consented();
    String history = path(application, "data-versions");

    var refused = api().get(history, ekyc());
    assertThat(refused.status()).isEqualTo(403);
    assertThat(Contracts.problems("openapi.yaml", "Problem", refused.json())).isEmpty();
    assertThat(status(Settings.ISSUER.service("notification"), history)).isEqualTo(403);
    assertThat(consent(application, PROCESSING, "k").status()).isNotEqualTo(403);
    assertThat(
            api()
                .keyed(path(application, "consents"), ekyc(), "k", consentBody(PROCESSING, "v9"))
                .status())
        .isEqualTo(403);
    assertThat(api().post("/v1/dead-letter-replays", onboarding(), "").status()).isEqualTo(403);
    assertThat(status(Settings.ISSUER.person("auditor-1", "auditor"), reading(application)))
        .isEqualTo(403);
  }

  @Test
  @Tag("AUTHZ-005")
  @Tag("AUTHZ-06")
  void neitherServicesNorPeopleCanTakeAnotherPlace() {
    UUID application = consented();

    // A service may not write values of a source that is not its own.
    assertThat(change(onboarding(), application, "CHIP", "{\"fullName\":\"X\"}", "esc1").status())
        .isEqualTo(403);
    assertThat(change(ekyc(), application, "CUSTOMER", "{\"fullName\":\"X\"}", "esc2").status())
        .isEqualTo(403);
    // A person, even an operator, is not a service.
    String operator = Settings.ISSUER.person("operator-1", "operator", "onboarding");
    assertThat(status(operator, reading(application))).isEqualTo(403);
    assertThat(change(operator, application, "CUSTOMER", CUSTOMER_VALUES, "esc3").status())
        .isEqualTo(403);
    assertThat(rows("customer_data_version", application)).isZero();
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
            "/v1/applications/" + UUID.randomUUID() + "/other",
            "/actuator",
            "/actuator/env",
            "/error",
            "/v3/api-docs",
            "/swagger-ui/index.html")) {
      assertThat(status(null, path)).as(path).isEqualTo(401);
      assertThat(status(onboarding(), path)).as(path).isEqualTo(403);
    }
    assertThat(api().send("DELETE", reading(UUID.randomUUID()), onboarding(), null, "").status())
        .isEqualTo(403);
  }

  @Test
  @Tag("ARCH-SEC-07")
  void everyOperationRefusesUnknownClientsAndMissingTokens() {
    String stranger = Settings.ISSUER.service("unknown-client");

    var operations =
        handlers.getHandlerMethods().keySet().stream()
            .filter(info -> info.getPatternValues().stream().anyMatch(p -> p.startsWith("/v1/")))
            .toList();

    assertThat(operations).hasSize(6);
    for (var operation : operations) {
      String path =
          operation
              .getPatternValues()
              .iterator()
              .next()
              .replace("{applicationId}", UUID.randomUUID().toString());
      String method = operation.getMethodsCondition().getMethods().iterator().next().name();
      assertThat(api().send(method, path, stranger, null, "").status())
          .as(method + " " + path)
          .isEqualTo(403);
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
  void noOtherOriginIsAllowed() throws IOException, InterruptedException {
    var preflight =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + reading(UUID.randomUUID())))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "https://attacker.test")
            .header("Access-Control-Request-Method", "GET")
            .build();

    var answer = HttpClient.newHttpClient().send(preflight, HttpResponse.BodyHandlers.discarding());

    assertThat(answer.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
  }

  @Test
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  void thereIsNoSessionAndNoCookieThatCouldBeForged() {
    var served = api().get(reading(consented()), onboarding());

    assertThat(served.header("Set-Cookie")).isEmpty();
    assertThat(api().get(reading(UUID.randomUUID()), null).header("Set-Cookie")).isEmpty();
    // A browser would send only a cookie; without the bearer token nothing happens.
    assertThat(api().keyed(reading(UUID.randomUUID()), null, "k", "{}").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUDIT-01")
  @Tag("AUDIT-02")
  @Tag("DATA-02")
  @Tag("OBS-006")
  @Tag("OBS-007")
  void refusalsAreLoggedInEcsWithoutTheTokenOrTheData(CapturedOutput output) {
    UUID application = withData();
    String forged = Settings.ISSUER.forged("onboarding");
    String stranger = Settings.ISSUER.service("unknown-client");

    api().get(reading(application), forged);
    api().get(reading(application), stranger);
    change(onboarding(), application, "CHIP", "{\"fullName\":\"Secret Name\"}", "log");

    String line =
        output.getOut().lines().filter(l -> l.contains("access denied")).findFirst().orElseThrow();
    var log = Events.JSON.readTree(line);
    assertThat(log.has("@timestamp")).isTrue();
    assertThat(log.path("log").path("level").asString()).isEqualTo("WARN");
    assertThat(log.path("service").path("name").asString()).isEqualTo("application");
    assertThat(line).contains("GET /v1/applications").contains("service-account-unknown-client");
    assertThat(output.getOut())
        .contains("authentication failed")
        .contains("authorization refused")
        .doesNotContain(application.toString() + "/consents")
        .doesNotContain(forged)
        .doesNotContain(stranger)
        .doesNotContain("Bearer ey")
        .doesNotContain("Secret Name")
        .doesNotContain("Nguyen")
        .doesNotContain("owner-password")
        .doesNotContain(Settings.KEY_ONE);
  }
}
