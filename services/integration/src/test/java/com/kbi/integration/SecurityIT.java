package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.integration.domain.Operation;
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

  private int status(String token) {
    return api().post(SEARCH.path(), token, SEARCH.body(UUID.randomUUID(), "s")).status();
  }

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-09")
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-07")
  void serviceWithValidTokenIsServed() {
    assertThat(status(token("screening"))).isEqualTo(200);
  }

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void requestWithoutTokenIsRefused() {
    assertThat(status(null)).isEqualTo(401);
    assertThat(api().post("/v1/dead-letter-replays", null, "").status()).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-002")
  @Tag("AUTHN-005")
  @Tag("AUTHN-02")
  void tokenSignedByAnotherKeyIsRefused() {
    assertThat(status(Settings.ISSUER.forged("screening"))).isEqualTo(401);
    assertThat(status("not-a-token")).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-004")
  @Tag("AUTHN-03")
  void anExpiredTokenIsRefused() {
    assertThat(status(Settings.ISSUER.expired("screening"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  void anotherIssuerOrAudienceIsRefused() {
    assertThat(status(Settings.ISSUER.from("https://other.test/realms/kbi", "screening")))
        .isEqualTo(401);
    assertThat(status(Settings.ISSUER.forAudience("audit", "screening"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-07")
  void refreshTokenIsNotAnAccessToken() {
    // A refresh token is addressed to the issuer, even when signed with a published key.
    assertThat(status(Settings.ISSUER.forAudience(Issuer.NAME, "screening"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHN-06")
  void symmetricSigningAlgorithmIsRefused() {
    assertThat(status(Settings.ISSUER.symmetric("screening"))).isEqualTo(401);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-005")
  @Tag("AUTHZ-01")
  @Tag("AUTHZ-02")
  @Tag("AUTHZ-04")
  @Tag("AUTHZ-06")
  void everyOperationAllowsItsOwnCallersOnly() {
    List<String> clients =
        List.of(
            "onboarding",
            "document",
            "ekyc",
            "identity",
            "screening",
            "risk",
            "review",
            "provisioning",
            "notification",
            "application",
            "audit");
    final UUID application = UUID.randomUUID();
    for (Example example :
        List.of(
            CHIP,
            IDENTITY,
            EXTRACT,
            MATCH,
            ATTACK,
            SEARCH,
            SIM,
            SMS,
            PUSH,
            EMAIL,
            FIND_CUSTOMER,
            FIND_REFERENCE,
            CUSTOMER,
            ACCOUNT,
            CLOSURE,
            SIGNING)) {
      var operation =
          java.util.Arrays.stream(Operation.values())
              .filter(candidate -> candidate.callers().contains(example.caller()))
              .findAny();
      assertThat(operation).isPresent();
      for (String client : clients) {
        // A body without data: refused callers get 403, allowed ones reach validation.
        var answer = api().post(example.path(), token(client), "{}");
        boolean allowed = answer.status() != 403;
        boolean expected =
            java.util.Arrays.stream(Operation.values())
                .anyMatch(candidate ->
                    candidate.id().equals(operationId(example))
                        && candidate.callers().contains(client));
        assertThat(allowed).as(example.path() + " " + client).isEqualTo(expected);
      }
    }
    String operator = Settings.ISSUER.person("operator-1", "operator", "screening");
    assertThat(status(operator)).isEqualTo(403);
    assertThat(api().post("/v1/dead-letter-replays", token("screening"), "").status())
        .isEqualTo(403);
    assertThat(rows("provider_operation", application)).isZero();
  }

  private static String operationId(Example example) {
    return switch (example.simulated()) {
      case "watchlist/search" -> "search-watchlists";
      case "telco/sim-owner" -> "check-sim-owner";
      case "telco/sms" -> "send-sms";
      case "push/send" -> "send-push";
      case "email/send" -> "send-email";
      case "core-banking/close" -> "close-records";
      case "e-signature/start-signing" -> "start-signing";
      default -> example.simulated().substring(example.simulated().indexOf('/') + 1);
    };
  }

  @Test
  @Tag("CONFIG-07")
  @Tag("CONFIG-01")
  @Tag("CONFIG-02")
  @Tag("CONFIG-08")
  @Tag("AUTHZ-08")
  void anythingWithoutRuleIsDenied() {
    for (String path :
        List.of("/v1/unknown", "/actuator", "/actuator/env", "/error", "/v3/api-docs")) {
      assertThat(api().get(path, null).status()).as(path).isEqualTo(401);
      assertThat(api().get(path, token("screening")).status()).as(path).isEqualTo(403);
    }
    assertThat(api().send("DELETE", SEARCH.path(), token("screening"), null, "").status())
        .isEqualTo(403);
  }

  @Test
  @Tag("ARCH-SEC-07")
  void everyOperationRefusesUnknownClientsAndMissingTokens() {
    String stranger = Settings.ISSUER.service("unknown-client");

    var paths =
        handlers.getHandlerMethods().keySet().stream()
            .flatMap(info -> info.getPatternValues().stream())
            .filter(path -> path.startsWith("/v1/") && !path.startsWith("/v1/callbacks/"))
            .toList();

    // The 17 operations and the replay of dead letters.
    assertThat(paths).hasSize(18);
    for (String path : paths) {
      assertThat(api().post(path, stranger, "{}").status()).as(path).isEqualTo(403);
      assertThat(api().post(path, null, "{}").status()).as(path).isEqualTo(401);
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
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + SEARCH.path()))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "https://attacker.test")
            .header("Access-Control-Request-Method", "POST")
            .build();

    var answer = HttpClient.newHttpClient().send(preflight, HttpResponse.BodyHandlers.discarding());

    assertThat(answer.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
  }

  @Test
  @Tag("CONFIG-04")
  @Tag("CONFIG-09")
  void thereIsNoSessionAndNoCookieThatCouldBeForged() {
    var served = api().post(SEARCH.path(), token("screening"), SEARCH.body(UUID.randomUUID(), "c"));

    assertThat(served.header("Set-Cookie")).isEmpty();
    // The refusal of a request without a token keeps its cross-site token in a cookie, not in a
    // session.
    assertThat(api().post(SEARCH.path(), null, "{}").header("Set-Cookie"))
        .doesNotContain("JSESSIONID");
  }

  @Test
  @Tag("AUDIT-01")
  @Tag("AUDIT-02")
  @Tag("DATA-02")
  @Tag("OBS-006")
  @Tag("OBS-007")
  void refusalsAreLoggedInEcsWithoutTheTokenOrTheData(CapturedOutput output) {
    String forged = Settings.ISSUER.forged("screening");
    String stranger = Settings.ISSUER.service("unknown-client");

    status(forged);
    status(stranger);
    api().post(SEARCH.path(), token("screening"), SEARCH.body(UUID.randomUUID(), "logged"));

    String line =
        output.getOut().lines().filter(l -> l.contains("access denied")).findFirst().orElseThrow();
    var log = Events.JSON.readTree(line);
    assertThat(log.has("@timestamp")).isTrue();
    assertThat(log.path("log").path("level").asString()).isEqualTo("WARN");
    assertThat(log.path("service").path("name").asString()).isEqualTo("integration");
    assertThat(line).contains("service-account-unknown-client");
    assertThat(output.getOut())
        .contains("authentication failed")
        .doesNotContain(forged)
        .doesNotContain(stranger)
        .doesNotContain("Bearer ey")
        .doesNotContain("Nguyen")
        .doesNotContain("owner-password")
        .doesNotContain(Simulator.CREDENTIAL)
        .doesNotContain(Settings.CALLBACK_KEY);
  }
}
