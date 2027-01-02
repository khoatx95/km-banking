package com.kbi.document;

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
  private static final String FILES = "/v1/applications/" + UUID.randomUUID() + "/files";

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlers;

  private int list(String token) {
    return api().get(FILES, token).status();
  }

  private int uploadWith(UUID application, String token) {
    return api()
        .upload(path(application, UUID.randomUUID(), "SELFIE"), token, "image/jpeg", jpeg())
        .status();
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void callersWithValidTokensAreServed() {
    UUID application = applicant();

    assertThat(list(ekyc())).isEqualTo(200);
    assertThat(list(review())).isEqualTo(200);
    assertThat(uploadWith(application, customer(application))).isEqualTo(200);
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void requestWithoutTokenIsRefused() {
    assertThat(list(null)).isEqualTo(401);
    assertThat(uploadWith(UUID.randomUUID(), null)).isEqualTo(401);
    assertThat(api().post("/v1/dead-letter-replays", null, "").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void tokenSignedByAnotherKeyIsRefused() {
    assertThat(list(Settings.ISSUER.forged("ekyc"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void expiredTokenIsRefused() {
    UUID application = applicant();

    assertThat(list(Settings.ISSUER.expired("ekyc"))).isEqualTo(401);
    assertThat(uploadWith(application, Settings.ISSUER.step(application, "document", -120)))
        .isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  @Tag("AUTHN-06")
  @Tag("AUTHN-07")
  void anotherIssuerAudienceAlgorithmOrRefreshTokenIsRefused() {
    UUID application = applicant();

    assertThat(list(Settings.ISSUER.from("https://elsewhere.example", "ekyc"))).isEqualTo(401);
    assertThat(list(Settings.ISSUER.forAudience("application", "ekyc"))).isEqualTo(401);
    // A refresh token is addressed to the issuer, even when signed with a published key.
    assertThat(list(Settings.ISSUER.forAudience(Issuer.NAME, "ekyc"))).isEqualTo(401);
    assertThat(list(Settings.ISSUER.symmetric("ekyc"))).isEqualTo(401);
    // A step token for another service, one that lives too long and a service token on the upload.
    assertThat(uploadWith(application, Settings.ISSUER.step(application, "onboarding", 300)))
        .isEqualTo(401);
    assertThat(uploadWith(application, Settings.ISSUER.step(application, "document", 3600)))
        .isEqualTo(401);
    assertThat(uploadWith(application, ekyc())).isEqualTo(401);
    assertThat(list(customer(application))).isEqualTo(401);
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
    UUID application = applicant();

    assertThat(list(integration())).isEqualTo(403);
    assertThat(list(operator())).isEqualTo(403);
    assertThat(askGrant(integration(), application, UUID.randomUUID(), "integration").status())
        .isEqualTo(403);
    assertThat(api().post("/v1/dead-letter-replays", ekyc(), "").status()).isEqualTo(403);
    // The step token of one application cannot add a file to another.
    assertThat(uploadWith(application, customer(UUID.randomUUID()))).isEqualTo(404);
    assertThat(rows("stored_file", application)).isZero();
  }

  @Test
  @Tag("CONFIG-07")
  @Tag("CONFIG-01")
  @Tag("CONFIG-02")
  @Tag("CONFIG-08")
  @Tag("AUTHZ-08")
  void anythingWithoutRuleIsDenied() {
    assertThat(api().get("/v1/unknown", ekyc()).status()).isEqualTo(403);
    assertThat(api().get("/actuator/env", operator()).status()).isEqualTo(403);
    assertThat(api().send("DELETE", FILES, ekyc(), null, "application/json").status())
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

    assertThat(operations).hasSize(8);
    for (var operation : operations) {
      String path =
          operation
              .getPatternValues()
              .iterator()
              .next()
              .replace("{applicationId}", UUID.randomUUID().toString())
              .replace("{recoveryId}", UUID.randomUUID().toString())
              .replace("{fileId}", UUID.randomUUID().toString())
              .replace("{grant}", "a".repeat(43))
              .replace("{version}", TERMS);
      String method = operation.getMethodsCondition().getMethods().iterator().next().name();
      // What takes the step token does not authenticate a service token at all.
      boolean applicant = "PUT".equals(method) || path.contains("/terms/");
      int unknown = applicant ? 401 : 403;
      assertThat(api().send(method, path, stranger, null, "application/json").status())
          .as(method + " " + path)
          .isEqualTo(unknown);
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
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + FILES))
            .header("Authorization", "Bearer " + ekyc())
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
    String forged = Settings.ISSUER.forged("ekyc");
    String stranger = Settings.ISSUER.service("unknown-client");
    UUID application = applicant();

    list(forged);
    list(stranger);
    UUID command = UUID.randomUUID();
    started(application, command);
    String grant = grant(ekyc(), application, stored(application, "SELFIE", jpeg()), "ekyc");
    api().download(content(grant), ekyc());

    assertThat(output.getAll())
        .contains("authentication failed")
        .contains("access denied")
        .contains("\"service\":{\"name\":\"document\"")
        .doesNotContain(forged)
        .doesNotContain(stranger)
        .doesNotContain(grant)
        .doesNotContain("NGUYEN VAN A");
    assertThat(events(application, "document.audit-recorded.v1"))
        .allMatch(event -> event.contains("\"actor\":\"document\""))
        .noneMatch(event -> event.contains(grant) || event.contains("NGUYEN VAN A"));
  }
}
