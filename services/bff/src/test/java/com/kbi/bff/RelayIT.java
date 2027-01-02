package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** Each operation reaches its owner once, with the proof it needs (PRD-004 FR-004 to FR-006). */
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class RelayIT extends Stack {
  private static final String APPLICATION = "/v1/applications/" + ID;

  /** One operation of the app, and what the owner has to see of it. */
  private record Expected(
      String method, String path, Upstream owner, String body, boolean customer, boolean key) {}

  private static List<Expected> operations() {
    return List.of(
        new Expected("POST", "/v1/phone-verifications", ONBOARDING, "{\"a\":1}", false, false),
        new Expected(
            "POST",
            "/v1/phone-verifications/" + OTHER_ID + "/attempts",
            ONBOARDING,
            "{}",
            false,
            false),
        new Expected("POST", "/v1/applications", ONBOARDING, "{\"b\":2}", false, true),
        new Expected("POST", APPLICATION + "/challenges", IDENTITY, "", false, false),
        new Expected("POST", APPLICATION + "/step-tokens", IDENTITY, "{\"c\":3}", false, false),
        new Expected("GET", APPLICATION, ONBOARDING, "", true, false),
        new Expected(
            "POST",
            APPLICATION + "/consents",
            ONBOARDING,
            "{\"purpose\":\"BIOMETRIC\",\"textVersion\":\"local-1\"}",
            true,
            true),
        new Expected("POST", APPLICATION + "/data", ONBOARDING, "{\"e\":5}", true, true),
        new Expected("POST", APPLICATION + "/passkey-options", ONBOARDING, "", true, false),
        new Expected("POST", APPLICATION + "/passkeys", ONBOARDING, "{\"f\":6}", true, true),
        new Expected("POST", APPLICATION + "/submissions", ONBOARDING, "", true, true),
        new Expected(
            "POST", APPLICATION + "/terms-acceptances", ONBOARDING, "{\"g\":7}", true, true),
        new Expected("POST", APPLICATION + "/cancellations", ONBOARDING, "", true, true),
        new Expected("PUT", APPLICATION + "/push-target", NOTIFICATION, "{\"h\":8}", true, false),
        new Expected(
            "POST",
            APPLICATION + "/messages/" + OTHER_ID + "/receipt",
            NOTIFICATION,
            "",
            true,
            false));
  }

  private static final String RECOVERY = "/v1/recoveries/" + OTHER_ID;

  /** The operations of PRD-005, which reach their owners in the same way. */
  private static List<Expected> recoveryOperations() {
    return List.of(
        new Expected("POST", "/v1/recovery-verifications", IDENTITY, "{\"a\":1}", false, false),
        new Expected(
            "POST",
            "/v1/recovery-verifications/" + OTHER_ID + "/attempts",
            IDENTITY,
            "{}",
            false,
            false),
        new Expected("POST", "/v1/credential-suspensions", IDENTITY, "{\"b\":2}", false, true),
        new Expected("POST", "/v1/recoveries", IDENTITY, "{\"c\":3}", false, true),
        new Expected("POST", RECOVERY + "/challenges", IDENTITY, "", false, false),
        new Expected("POST", RECOVERY + "/tokens", IDENTITY, "{\"d\":4}", false, false),
        new Expected("GET", RECOVERY + "/status", IDENTITY, "", true, false),
        new Expected("POST", RECOVERY + "/passkey-options", IDENTITY, "", true, false),
        new Expected("POST", RECOVERY + "/passkeys", IDENTITY, "{\"e\":5}", true, true),
        new Expected(
            "POST", RECOVERY + "/consents", IDENTITY, "{\"textVersion\":\"local-1\"}", true, true),
        new Expected("POST", RECOVERY + "/submission", IDENTITY, "", true, true),
        new Expected("POST", RECOVERY + "/cancellation", IDENTITY, "", true, true),
        new Expected("PUT", RECOVERY + "/push-target", NOTIFICATION, "{\"f\":6}", true, false),
        new Expected(
            "POST", APPLICATION + "/recovery-challenges", IDENTITY, "{\"g\":7}", false, false),
        new Expected(
            "POST", APPLICATION + "/recovery-confirmations", IDENTITY, "{\"h\":8}", false, true),
        new Expected(
            "POST", APPLICATION + "/recovery-objections", IDENTITY, "{\"i\":9}", false, true),
        new Expected(
            "POST", APPLICATION + "/authentication-challenges", IDENTITY, "", false, false),
        new Expected("POST", APPLICATION + "/authentications", IDENTITY, "{}", false, false));
  }

  @Test
  @Tag("API-001")
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void everyOperationReachesItsOwnerWithItsProof() {
    var all = new java.util.ArrayList<>(operations());
    all.addAll(recoveryOperations());
    for (Expected expected : all) {
      var request = expected.customer() ? customer(expected.path()) : request(expected.path());
      if (expected.key()) {
        request.header("Idempotency-Key", "key-of-the-app");
      }
      var publisher =
          expected.body().isEmpty()
              ? HttpRequest.BodyPublishers.noBody()
              : HttpRequest.BodyPublishers.ofString(expected.body());
      if (!expected.body().isEmpty()) {
        request.header("Content-Type", "application/json");
      }
      expected.owner().received.clear();

      var answer = send(request.method(expected.method(), publisher));

      assertThat(answer.statusCode()).as(expected.path()).isEqualTo(200);
      assertThat(answer.body()).isEqualTo("{\"from\":\"owner\"}");
      assertThat(answer.headers().firstValue("Content-Type")).contains("application/json");
      assertThat(answer.headers().firstValue("Cache-Control")).contains("no-store");
      assertThat(expected.owner().received).as(expected.path()).hasSize(1);
      var seen = expected.owner().last();
      assertThat(seen.method()).isEqualTo(expected.method());
      assertThat(seen.path()).isEqualTo(expected.path());
      assertThat(seen.headers().get("authorization"))
          .isEqualTo(expected.customer() ? APP_TOKEN : OWN_TOKEN);
      assertThat(seen.headers().get("idempotency-key"))
          .isEqualTo(expected.key() ? "key-of-the-app" : null);
      assertThat(seen.length()).isEqualTo(expected.body().length());
      assertThat(seen.digest())
          .isEqualTo(
              Upstream.hash(expected.body().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
      if (!expected.body().isEmpty()) {
        assertThat(seen.headers().get("content-type")).isEqualTo("application/json");
      }
    }
  }

  @Test
  @Tag("EXT-003")
  void ownTokenIsAskedOncePerAudienceAndKeptUntilItIsNearItsEnd() {
    KEYCLOAK.answer =
        "{\"access_token\":\"own-token-of-bff\",\"expires_in\":300}"
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
    KEYCLOAK.received.clear();

    for (int call = 0; call < 3; call++) {
      send(json(request("/v1/phone-verifications"), "POST", "{}"));
      send(request("/v1/applications/" + ID + "/challenges").POST(noBody()));
    }

    // The token of the test before expired at once; each audience got a new one and keeps it.
    assertThat(KEYCLOAK.received.size()).isLessThanOrEqualTo(2);
  }

  @Test
  @Tag("IDEM-006")
  @Tag("RES-002")
  void refusedStepIsNotRepeatedByBffAndMayBeSentAgainWithItsKey() {
    ONBOARDING.status = 503;
    var first = submit();
    ONBOARDING.status = 200;
    var second = submit();

    assertThat(first.statusCode()).isEqualTo(503);
    assertThat(second.statusCode()).isEqualTo(200);
    assertThat(ONBOARDING.received).hasSize(2);
    assertThat(ONBOARDING.received)
        .extracting(seen -> seen.headers().get("idempotency-key"))
        .containsOnly("the-same-key");
  }

  private java.net.http.HttpResponse<String> submit() {
    return send(
        customer("/v1/applications/" + ID + "/submissions")
            .header("Idempotency-Key", "the-same-key")
            .POST(noBody()));
  }

  private static HttpRequest.BodyPublisher noBody() {
    return HttpRequest.BodyPublishers.noBody();
  }
}
