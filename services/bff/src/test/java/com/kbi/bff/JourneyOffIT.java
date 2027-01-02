package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** With the journey switched off every operation answers 503 (SAD-004). */
@TestPropertySource(properties = "bff.features.journey-enabled=false")
class JourneyOffIT extends Stack {
  @Test
  @Tag("CFG-007")
  @Tag("CONFIG-05")
  void noOperationIsServedAndHealthStays() {
    for (var answer :
        java.util.List.of(
            send(request("/v1/consent-texts").GET()),
            send(customer("/v1/applications/" + ID).GET()),
            send(json(request("/v1/phone-verifications"), "POST", "{}")))) {
      assertThat(answer.statusCode()).isEqualTo(503);
      assertThat(answer.headers().firstValue("Retry-After")).contains("60");
      assertThat(Contracts.problems("Problem", answer.body())).isEmpty();
    }
    assertThat(send(request("/actuator/health/readiness").GET()).statusCode()).isEqualTo(200);
    assertThat(ONBOARDING.received).isEmpty();
    assertThat(KEYCLOAK.received).isEmpty();
  }

  @Test
  @Tag("CFG-007")
  void suspendingAndObjectingHaveNoSwitch() {
    String application = "/v1/applications/" + ID;
    for (var answer :
        java.util.List.of(
            send(json(request("/v1/recovery-verifications"), "POST", "{}")),
            send(json(request("/v1/recovery-verifications/" + ID + "/attempts"), "POST", "{}")),
            send(
                json(request("/v1/credential-suspensions"), "POST", "{}")
                    .header("Idempotency-Key", "k")),
            send(json(request(application + "/recovery-challenges"), "POST", "{}")),
            send(
                json(request(application + "/recovery-objections"), "POST", "{}")
                    .header("Idempotency-Key", "k")))) {
      assertThat(answer.statusCode()).isEqualTo(200);
    }

    var recovery =
        send(json(request("/v1/recoveries"), "POST", "{}").header("Idempotency-Key", "k"));

    assertThat(recovery.statusCode()).isEqualTo(503);
    assertThat(IDENTITY.received).hasSize(5);
  }
}
