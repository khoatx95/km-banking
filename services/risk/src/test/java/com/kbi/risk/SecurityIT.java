package com.kbi.risk;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
  private static final String DECISION = "/v1/decisions/" + UUID.randomUUID();

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlers;

  private int read(String token) {
    return api().get(DECISION, token).status();
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void callersWithValidTokensAreServed() {
    assertThat(read(review())).isEqualTo(404);
    assertThat(api().post("/v1/dead-letter-replays", operator(), "").status()).isEqualTo(202);
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void requestWithoutTokenIsRefused() {
    assertThat(read(null)).isEqualTo(401);
    assertThat(api().post("/v1/dead-letter-replays", null, "").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void tokenSignedByAnotherKeyIsRefused() {
    assertThat(read(Settings.ISSUER.forged("review"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void expiredTokenIsRefused() {
    assertThat(read(Settings.ISSUER.expired("review"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  @Tag("AUTHN-06")
  @Tag("AUTHN-07")
  void anotherIssuerAudienceAlgorithmOrRefreshTokenIsRefused() {
    assertThat(read(Settings.ISSUER.from("https://elsewhere.example", "review"))).isEqualTo(401);
    assertThat(read(Settings.ISSUER.forAudience("application", "review"))).isEqualTo(401);
    // A refresh token is addressed to the issuer, even when signed with a published key.
    assertThat(read(Settings.ISSUER.forAudience(Issuer.NAME, "review"))).isEqualTo(401);
    assertThat(read(Settings.ISSUER.symmetric("review"))).isEqualTo(401);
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
    assertThat(read(Settings.ISSUER.service("onboarding"))).isEqualTo(403);
    assertThat(read(risk())).isEqualTo(403);
    assertThat(read(Settings.ISSUER.person("alice", "compliance"))).isEqualTo(403);
    assertThat(read(operator())).isEqualTo(403);
    assertThat(api().post("/v1/dead-letter-replays", risk(), "").status()).isEqualTo(403);
  }

  @Test
  @Tag("CONFIG-07")
  @Tag("CONFIG-01")
  @Tag("CONFIG-02")
  @Tag("CONFIG-08")
  @Tag("AUTHZ-08")
  void anythingWithoutRuleIsDenied() {
    assertThat(api().get("/v1/unknown", review()).status()).isEqualTo(403);
    assertThat(api().get("/actuator/env", operator()).status()).isEqualTo(403);
    assertThat(api().send("DELETE", DECISION, review(), null, "application/json").status())
        .isIn(403, 405);
  }

  @Test
  @Tag("ARCH-SEC-07")
  void everyOperationRefusesUnknownCallersAndMissingTokens() {
    String stranger = Settings.ISSUER.service("unknown-client");
    var operations =
        handlers.getHandlerMethods().keySet().stream()
            .filter(info -> info.getPatternValues().stream().anyMatch(p -> p.startsWith("/v1/")))
            .toList();

    assertThat(operations).hasSize(2);
    for (var operation : operations) {
      String path =
          operation
              .getPatternValues()
              .iterator()
              .next()
              .replace("{decisionId}", UUID.randomUUID().toString());
      String method = operation.getMethodsCondition().getMethods().iterator().next().name();
      assertThat(api().send(method, path, stranger, null, "application/json").status())
          .as(method + " " + path)
          .isEqualTo(403);
      assertThat(api().send(method, path, null, null, "application/json").status())
          .as(method + " " + path)
          .isEqualTo(401);
    }
  }

  @Test
  @Tag("AUTHZ-006")
  void healthIsPublic() {
    assertThat(api().get("/actuator/health/liveness", null).status()).isEqualTo(200);
  }

  @Test
  @Tag("CONFIG-03")
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  void thereIsNoOtherOriginNoSessionAndNoCookie() throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + DECISION))
            .header("Authorization", "Bearer " + review())
            .header("Origin", "https://evil.example")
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
  @Tag("AUDIT-05")
  @Tag("DATA-02")
  @Tag("OBS-006")
  @Tag("OBS-007")
  void refusalsAreLoggedInEcsWithoutTokensOrData(CapturedOutput output) {
    String forged = Settings.ISSUER.forged("review");
    String stranger = Settings.ISSUER.service("unknown-client");
    Applicant applicant = applicant();

    read(forged);
    read(stranger);
    decide(applicant);

    assertThat(output.getAll())
        .contains("authentication failed")
        .contains("access denied")
        .contains("\"service\":{\"name\":\"risk\"")
        .doesNotContain(forged)
        .doesNotContain(stranger)
        .doesNotContain("001090000001")
        .doesNotContain("NGUYEN VAN TEST");
    assertThat(events(applicant.application(), "risk.audit-recorded.v1"))
        .allMatch(event -> event.contains("\"actor\":\"risk\""))
        .noneMatch(event -> event.contains("001090000001") || event.contains("NGUYEN"));
  }
}
