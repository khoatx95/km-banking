package com.kbi.audit;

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
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Real signed tokens against the running service. */
@ExtendWith(OutputCaptureExtension.class)
class SecurityIT extends Stack {
  private static final String SEARCH = "/v1/audit-entries?limit=1";

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHZ-001")
  void validTokenWithTheRoleIsServed() {
    assertThat(api().get(SEARCH, auditor()).status()).isEqualTo(200);
  }

  @Test
  @Tag("AUTHN-003")
  void requestWithoutTokenIsRefused() {
    assertThat(api().get(SEARCH, null).status()).isEqualTo(401);
    assertThat(api().post("/v1/dead-letter-replays", null, "").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  void tokenSignedByAnotherKeyIsRefused() {
    String forged = Settings.ISSUER.forged("auditor-1", "auditor");
    assertThat(api().get(SEARCH, forged).status()).isEqualTo(401);
    assertThat(api().get(SEARCH, "not-a-token").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  void anExpiredTokenIsRefused() {
    String expired = Settings.ISSUER.expired("auditor-1", "auditor");
    assertThat(api().get(SEARCH, expired).status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  void anotherIssuerOrAudienceIsRefused() {
    String issuer = Settings.ISSUER.from("https://other.test/realms/kbi", "a", "auditor");
    String audience = Settings.ISSUER.forAudience("another-service", "a", "auditor");
    assertThat(api().get(SEARCH, issuer).status()).isEqualTo(401);
    assertThat(api().get(SEARCH, audience).status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-07")
  void refreshTokenIsNotAccessToken() {
    // A refresh token is addressed to the issuer, even when signed with a published key.
    String refresh = Settings.ISSUER.forAudience(Issuer.NAME, "auditor-1", "auditor");
    assertThat(api().get(SEARCH, refresh).status()).isEqualTo(401);
  }

  @Test
  @Tag("CONFIG-03")
  void noOtherOriginIsAllowed() throws IOException, InterruptedException {
    var preflight =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/audit-entries"))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "https://attacker.test")
            .header("Access-Control-Request-Method", "GET")
            .build();

    var answer = HttpClient.newHttpClient().send(preflight, HttpResponse.BodyHandlers.discarding());

    assertThat(answer.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
  }

  @Test
  @Tag("AUTHN-06")
  void symmetricSigningAlgorithmIsRefused() {
    String symmetric = Settings.ISSUER.symmetric("auditor-1", "auditor");
    assertThat(api().get(SEARCH, symmetric).status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHZ-04")
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-02")
  void anotherRoleIsForbidden() {
    String operator = Settings.ISSUER.token("operator-1", "operator");
    var refused = api().get(SEARCH, operator);
    assertThat(refused.status()).isEqualTo(403);
    assertThat(Contracts.problems("openapi.yaml", "Problem", refused.json())).isEmpty();
    assertThat(api().get(SEARCH, compliance("c1")).status()).isEqualTo(403);
    assertThat(api().post("/v1/legal-holds", auditor(), "{}").status()).isEqualTo(403);
    assertThat(api().post("/v1/dead-letter-replays", auditor(), "").status()).isEqualTo(403);
    assertThat(api().get(SEARCH, Settings.ISSUER.token("nobody")).status()).isEqualTo(403);
  }

  @Test
  @Tag("AUTHZ-005")
  void tokenWithBothAuditorAndComplianceIsRefusedEverywhere() {
    String both = Settings.ISSUER.token("p", "auditor", "compliance");
    assertThat(api().get(SEARCH, both).status()).isEqualTo(403);
    assertThat(api().get("/v1/legal-holds/" + UUID.randomUUID(), both).status()).isEqualTo(403);
    assertThat(api().post("/v1/legal-holds", both, "{}").status()).isEqualTo(403);
  }

  @Test
  @Tag("CONFIG-07")
  @Tag("CONFIG-01")
  @Tag("CONFIG-08")
  @Tag("CONFIG-02")
  void anythingWithoutRuleIsDenied() {
    for (String path :
        List.of(
            "/v1/unknown",
            "/actuator",
            "/actuator/env",
            "/error",
            "/v3/api-docs",
            "/swagger-ui/index.html")) {
      assertThat(api().get(path, null).status()).as(path).isEqualTo(401);
      assertThat(api().get(path, auditor()).status()).as(path).isEqualTo(403);
    }
    assertThat(api().send("DELETE", "/v1/audit-entries", auditor(), null, "").status())
        .isEqualTo(403);
  }

  @Test
  @Tag("AUTHZ-006")
  void healthIsPublic() {
    assertThat(api().get("/actuator/health/liveness", null).status()).isEqualTo(200);
    assertThat(api().get("/actuator/health", null).body()).doesNotContain("components");
  }

  @Test
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  void thereIsNoSessionAndNoCookieThatCouldBeForged() {
    var served = api().get(SEARCH, auditor());
    assertThat(served.header("Set-Cookie")).isEmpty();
    assertThat(api().get(SEARCH, null).header("Set-Cookie")).isEmpty();
    // A browser would send only a cookie; without the bearer token nothing happens.
    var forged = api().post("/v1/legal-holds", null, "{}");
    assertThat(forged.status()).isEqualTo(401);
  }

  @Test
  @Tag("AUDIT-01")
  @Tag("AUDIT-02")
  @Tag("DATA-02")
  @Tag("OBS-007")
  @Tag("OBS-006")
  void refusalsAreLoggedInEcsWithoutTheToken(CapturedOutput output) {
    String forged = Settings.ISSUER.forged("auditor-1", "auditor");
    String operator = Settings.ISSUER.token("operator-9", "operator");

    api().get(SEARCH, forged);
    api().get(SEARCH, operator);

    String line =
        output.getOut().lines().filter(l -> l.contains("access denied")).findFirst().orElseThrow();
    var log = Events.JSON.readTree(line);
    assertThat(log.has("@timestamp")).isTrue();
    assertThat(log.path("log").path("level").asString()).isEqualTo("WARN");
    assertThat(log.path("service").path("name").asString()).isEqualTo("audit");
    assertThat(line).contains("GET /v1/audit-entries").contains("operator-9");
    assertThat(output.getOut())
        .contains("authentication failed")
        .doesNotContain(forged)
        .doesNotContain(operator)
        .doesNotContain("Bearer ey")
        .doesNotContain("owner-password")
        .doesNotContain(Containers.SECRET_ID);
  }
}
