package com.kbi.notification;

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
  private static final String REPLAYS = "/v1/dead-letter-replays";

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlers;

  private int read(String token) {
    return api().post(REPLAYS, token, "").status();
  }

  private int confirm(UUID application, String token) {
    return api()
        .post(
            "/v1/applications/" + application + "/messages/" + UUID.randomUUID() + "/receipt",
            token,
            "")
        .status();
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void callersWithValidTokensAreServed() {
    UUID application = UUID.randomUUID();

    assertThat(read(operator())).isEqualTo(202);
    // Known caller, unknown message.
    assertThat(confirm(application, step(application))).isEqualTo(404);
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void requestWithoutTokenIsRefused() {
    assertThat(read(null)).isEqualTo(401);
    assertThat(confirm(UUID.randomUUID(), null)).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void tokenSignedByAnotherKeyIsRefused() {
    assertThat(read(Settings.ISSUER.forged("olive"))).isEqualTo(401);
    // A token of a service is not a step token.
    assertThat(confirm(UUID.randomUUID(), Settings.ISSUER.service("bff"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void expiredTokenIsRefused() {
    UUID application = UUID.randomUUID();

    assertThat(read(Settings.ISSUER.expired("olive"))).isEqualTo(401);
    assertThat(confirm(application, Settings.ISSUER.step(application, "notification", -120)))
        .isEqualTo(401);
    // A step token lives five minutes at most (FR-012).
    assertThat(confirm(application, Settings.ISSUER.step(application, "notification", 3600)))
        .isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  @Tag("AUTHN-06")
  @Tag("AUTHN-07")
  void anotherIssuerAudienceAlgorithmOrRefreshTokenIsRefused() {
    UUID application = UUID.randomUUID();

    assertThat(read(Settings.ISSUER.from("https://elsewhere.example", "olive"))).isEqualTo(401);
    assertThat(read(Settings.ISSUER.forAudience("application", "olive"))).isEqualTo(401);
    // A refresh token is addressed to the issuer, even when signed with a published key.
    assertThat(read(Settings.ISSUER.forAudience(Issuer.NAME, "olive"))).isEqualTo(401);
    assertThat(read(Settings.ISSUER.symmetric("olive"))).isEqualTo(401);
    assertThat(confirm(application, Settings.ISSUER.step(application, "document", 300)))
        .isEqualTo(401);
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
  void callerOfAnotherPartOfTheApiOrAnotherApplicationIsForbidden() {
    UUID application = UUID.randomUUID();

    assertThat(read(Settings.ISSUER.service("onboarding"))).isEqualTo(403);
    assertThat(read(Settings.ISSUER.person("alice", "compliance"))).isEqualTo(403);
    // A step token is not a token of staff, and names one application only.
    assertThat(read(step(application))).isEqualTo(401);
    assertThat(confirm(application, step(UUID.randomUUID()))).isEqualTo(404);
  }

  @Test
  @Tag("CONFIG-07")
  @Tag("CONFIG-01")
  @Tag("CONFIG-02")
  @Tag("CONFIG-08")
  @Tag("AUTHZ-08")
  void anythingWithoutRuleIsDenied() {
    assertThat(api().get("/v1/unknown", operator()).status()).isEqualTo(403);
    assertThat(api().get("/actuator/env", operator()).status()).isEqualTo(403);
    assertThat(api().send("DELETE", REPLAYS, operator(), null, "application/json").status())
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

    assertThat(operations).hasSize(4);
    for (var operation : operations) {
      String path =
          operation
              .getPatternValues()
              .iterator()
              .next()
              .replace("{applicationId}", UUID.randomUUID().toString())
              .replace("{messageId}", UUID.randomUUID().toString())
              .replace("{recoveryId}", UUID.randomUUID().toString());
      String method = operation.getMethodsCondition().getMethods().iterator().next().name();
      assertThat(api().send(method, path, stranger, "{}", "application/json").status())
          .as(method + " " + path)
          .isIn(401, 403);
      assertThat(api().send(method, path, null, "{}", "application/json").status())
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
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + REPLAYS))
            .header("Authorization", "Bearer " + operator())
            .header("Origin", "https://evil.example")
            .POST(HttpRequest.BodyPublishers.noBody())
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
    String forged = Settings.ISSUER.forged("olive");
    String stranger = Settings.ISSUER.service("unknown-client");
    Applicant applicant = applicant();

    read(forged);
    read(stranger);
    changes(applicant.application(), "COMPLETED");
    dispatch();

    assertThat(output.getAll())
        .contains("authentication failed")
        .contains("access denied")
        .contains("\"service\":{\"name\":\"notification\"")
        .doesNotContain(forged)
        .doesNotContain(stranger)
        .doesNotContain(applicant.phone())
        .doesNotContain(applicant.email());
    assertThat(events(applicant.application(), "notification.audit-recorded.v1"))
        .isNotEmpty()
        .allMatch(event -> event.contains("\"actor\":\"notification\""))
        .noneMatch(event -> event.contains(applicant.phone()) || event.contains(applicant.email()));
  }
}
