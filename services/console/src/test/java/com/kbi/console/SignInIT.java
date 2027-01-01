package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Sign-in with PKCE and a second factor (PRD-004 FR-013, AC-012). */
class SignInIT extends Stack {
  @Test
  @Tag("AUTHN-006")
  @Tag("AUTHN-16")
  void theSignInAsksForNewAuthenticationWithSecondFactor() {
    var query = start().query();

    assertThat(query)
        .containsEntry("response_type", "code")
        .containsEntry("client_id", "console")
        .containsEntry("prompt", "login")
        .containsEntry("max_age", "0")
        .containsEntry("acr_values", "2")
        .containsEntry("code_challenge_method", "S256")
        .containsKeys("state", "nonce", "code_challenge");
  }

  @Test
  @Tag("CONFIG-09")
  @Tag("AUTHN-16")
  void completedSignInGivesSessionCookieThatNoScriptReads() {
    var started = start();

    HttpResponse<String> answer =
        callback(started, KEYCLOAK.authorize(started.query(), login("reviewer")));

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(answer.headers().firstValue("Location")).contains("/console");
    assertThat(answer.headers().allValues("Set-Cookie"))
        .anySatisfy(cookie ->
            assertThat(cookie)
                .startsWith("__Host-console=")
                .contains("Path=/", "Secure", "HttpOnly", "SameSite=Lax")
                .doesNotContain("Max-Age", "Domain"));
    assertThat(sessionRows()).isEqualTo(1);
  }

  @Test
  void withoutSecondFactorThereIsNoSessionAndKeycloakEndsItsOwn() {
    var started = start();
    var passwordOnly =
        new FakeKeycloak.Login(List.of("reviewer"), "1", CLOCK.instant(), "password-only");

    var answer = callback(started, KEYCLOAK.authorize(started.query(), passwordOnly));

    assertThat(answer.statusCode()).isEqualTo(403);
    assertThat(answer.body()).contains("second factor");
    assertThat(answer.headers().allValues("Set-Cookie")).isEmpty();
    assertThat(KEYCLOAK.ended).hasSize(1);
    assertThat(sessionRows()).isZero();
  }

  @Test
  void anEarlierAuthenticationOfKeycloakIsNotAccepted() {
    var started = start();
    var earlier =
        new FakeKeycloak.Login(
            List.of("reviewer"), "2", CLOCK.instant().minus(Duration.ofMinutes(20)), "earlier");

    var answer = callback(started, KEYCLOAK.authorize(started.query(), earlier));

    assertThat(answer.statusCode()).isEqualTo(403);
    assertThat(sessionRows()).isZero();
  }

  @Test
  void personWithoutRoleOfTheConsoleGetsNoSession() {
    var started = start();

    var answer = callback(started, KEYCLOAK.authorize(started.query(), login("default-roles-kbi")));

    assertThat(answer.statusCode()).isEqualTo(403);
    assertThat(sessionRows()).isZero();
  }

  @Test
  @Tag("AUTHN-13")
  void stateIsUsedOnce() {
    var started = start();
    callback(started, KEYCLOAK.authorize(started.query(), login("reviewer")));

    var again = callback(started, KEYCLOAK.authorize(started.query(), login("reviewer")));

    assertThat(again.statusCode()).isEqualTo(400);
  }

  @Test
  @Tag("AUTHN-13")
  void theAnswerOfAnotherBrowsersSignInIsRefused() {
    var mine = start();
    var theirs = start();
    String code = KEYCLOAK.authorize(theirs.query(), login("reviewer"));

    var answer =
        send(
            request("/console/callback?state=" + theirs.query().get("state") + "&code=" + code)
                .header("Cookie", mine.cookie())
                .GET());

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(sessionRows()).isZero();
  }

  @Test
  @Tag("AUTHN-14")
  void anIdTokenOfAnotherSignInIsRefused() {
    var started = start();
    KEYCLOAK.nonceOverride = "another";

    var answer = callback(started, KEYCLOAK.authorize(started.query(), login("reviewer")));

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(sessionRows()).isZero();
  }

  @Test
  void codeThatKeycloakRefusesEndsTheSignIn() {
    var answer = callback(start(), "not-a-code");

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(answer.body()).contains("Sign in again");
  }

  @Test
  void anAnswerWithoutCodeIsRefused() {
    var started = start();

    var answer =
        send(
            request("/console/callback?error=access_denied&state=" + started.query().get("state"))
                .header("Cookie", started.cookie())
                .GET());

    assertThat(answer.statusCode()).isEqualTo(400);
  }

  @Test
  @Tag("EXT-006")
  void anUnreachableKeycloakGivesNoSession() {
    var started = start();
    String code = KEYCLOAK.authorize(started.query(), login("reviewer"));
    KEYCLOAK.server.responder = request -> Upstream.Reply.json(500, "{}");

    var answer = callback(started, code);

    assertThat(answer.statusCode()).isEqualTo(503);
    assertThat(answer.headers().firstValue("Retry-After")).contains("10");
  }

  @Test
  @Tag("AUTHN-04")
  @Tag("AUTHN-05")
  @Tag("AUTHN-06")
  @Tag("AUTHN-006")
  @Tag("AUTHN-15")
  void anExpiredIdTokenOrOneOfAnotherIssuerAudienceOrSignatureIsRefused() {
    List<Runnable> forgeries =
        List.of(
            () -> KEYCLOAK.issuer = "https://attacker.example/realms/kbi",
            () -> KEYCLOAK.audience = "another-client",
            () -> KEYCLOAK.unsignedByUs = true,
            () -> KEYCLOAK.identitySeconds = -300);
    for (Runnable forge : forgeries) {
      KEYCLOAK.reset();
      forge.run();
      var started = start();

      var answer = callback(started, KEYCLOAK.authorize(started.query(), login("reviewer")));

      assertThat(answer.statusCode()).isEqualTo(400);
    }
    assertThat(sessionRows()).isZero();
  }
}
