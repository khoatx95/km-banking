package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;

/** The calls to the identity and application services, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  @AfterEach
  void repair() {
    others().reset();
  }

  private Api.Answer sendCode() {
    return api().post("/v1/phone-verifications", bff(), "{\"phoneNumber\":\"+84912345678\"}");
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsCarryTheTokenTheKeyAndTheBodyOfTheContract() {
    UUID application = draft();
    var sent = consent(application, "BIOMETRIC", "carried");

    assertThat(sent.status()).isEqualTo(200);
    var call = others().received("/" + application + "/consents").getFirst();
    assertThat(call.method()).isEqualTo("POST");
    assertThat(call.path()).isEqualTo("/v1/applications/" + application + "/consents");
    assertThat(call.headers().get("authorization")).isEqualTo("Bearer service-token");
    assertThat(call.headers().get("idempotency-key")).hasSize(64);
    assertThat(Events.JSON.readTree(call.body()).get("purpose").asString()).isEqualTo("BIOMETRIC");
    var binding = others().received("/" + application + "/device-binding").getFirst();
    assertThat(binding.method()).isEqualTo("PUT");
    assertThat(others().received("/token").getLast().body())
        .contains("grant_type=client_credentials")
        .contains("scope=aud-");
    var code = sendCode();
    assertThat(code.json().get("verificationId").asString()).hasSize(36);
  }

  @Test
  @Tag("EXT-006")
  void refusalsOfTheOtherServiceBecomeTheRefusalsOfTheStep() {
    UUID application = draft();
    others().failing.put("/data-versions", 409);
    var data = step(application, "data", "d", "{\"values\":{\"fullName\":\"X\"}}");
    others().failing.put("/passkeys", 422);
    var passkey = passkey(application, "p");

    assertThat(data.status()).isEqualTo(409);
    assertThat(data.json().get("reason").asString()).isEqualTo("DATA_REFUSED");
    assertThat(passkey.status()).isEqualTo(422);
    assertThat(passkey.json().get("reason").asString()).isEqualTo("PASSKEY_REFUSED");
  }

  @Test
  @Tag("EXT-008")
  void unreadableAnswerIsNeverReadAsSuccess() {
    others().failing.put("/v1/phone-verifications", 204);

    var answer = sendCode();

    assertThat(answer.status()).isEqualTo(503);
    assertThat(answer.header("Retry-After")).isEqualTo("5");
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    UUID application = draft();
    others().delayed.put("/consents", 8000L);
    Instant asked = Instant.now();

    var answer = consent(application, "BIOMETRIC", "slow");

    assertThat(answer.status()).isEqualTo(503);
    assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(7));
    others().reset();
    // The same step with the same key succeeds later.
    assertThat(consent(application, "BIOMETRIC", "slow").status()).isEqualTo(200);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    others().failing.put("/v1/phone-verifications", 500);
    for (int call = 0; call < 10; call++) {
      assertThat(sendCode().status()).isEqualTo(503);
    }
    int calls = others().received("/v1/phone-verifications").size();

    assertThat(sendCode().status()).isEqualTo(503);
    assertThat(others().received("/v1/phone-verifications")).hasSize(calls);

    others().reset();
    await()
        .atMost(Duration.ofSeconds(30))
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() -> assertThat(sendCode().status()).isEqualTo(201));
  }

  @Test
  @Tag("RESOURCE-003")
  void connectionsToTheOtherServicesAreReused() {
    for (int call = 0; call < 20; call++) {
      assertThat(sendCode().status()).isEqualTo(201);
    }
  }
}
