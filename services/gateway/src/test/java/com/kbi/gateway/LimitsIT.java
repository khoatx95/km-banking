package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** The limits of one address, as they are shipped (PRD-004 FR-003, AC-004). */
@TestPropertySource(properties = {"gateway.limits.requests=100", "gateway.limits.passwords=10"})
class LimitsIT extends Stack {
  private static final String PASSWORDS = "/api/v1/phone-verifications";

  @Test
  @Tag("RES-010")
  @Tag("ABUSE-01")
  @Tag("CON-001")
  @Tag("CON-003")
  @Tag("CON-007")
  @Tag("OBS-002")
  void theEleventhPasswordAndTheHundredAndFirstRequestGet429() {
    for (int ask = 0; ask < 9; ask++) {
      assertThat(post(PASSWORDS, "{}").statusCode()).isEqualTo(200);
    }
    // A code for a recovery counts against the same limit (PRD-005 FR-002).
    assertThat(post("/api/v1/recovery-verifications", "{}").statusCode()).isEqualTo(200);

    var eleventh = post(PASSWORDS, "{}");
    var encoded = post("/api/v1/phone%2Dverifications", "{}");

    assertThat(eleventh.statusCode()).isEqualTo(429);
    assertThat(Long.parseLong(eleventh.headers().firstValue("Retry-After").orElseThrow()))
        .isBetween(3500L, 3600L);
    assertThat(encoded.statusCode()).isEqualTo(429);
    assertThat(post("/api/v1/recovery-verifications/", "{}").statusCode()).isEqualTo(429);
    assertThat(APP.received).hasSize(10);

    // Ten requests are used; at the same time, exactly 90 of the next 120 are admitted.
    var answers =
        IntStream.range(0, 120)
            .mapToObj(call ->
                CompletableFuture.supplyAsync(() -> get("/api/v1/applications").statusCode()))
            .toList()
            .stream()
            .map(CompletableFuture::join)
            .toList();
    assertThat(answers.stream().filter(status -> status == 200).count()).isEqualTo(90);
    assertThat(answers.stream().filter(status -> status == 429).count()).isEqualTo(30);

    var forged =
        send(
            request("/api/v1/applications")
                .header("X-Forwarded-For", "203.0.113.9")
                .header("Forwarded", "for=203.0.113.9")
                .GET());
    var console = send(request("/console/a").POST(HttpRequest.BodyPublishers.noBody()));
    assertThat(forged.statusCode()).isEqualTo(429);
    assertThat(Long.parseLong(forged.headers().firstValue("Retry-After").orElseThrow()))
        .isBetween(1L, 60L);
    assertThat(console.statusCode()).isEqualTo(429);
    assertThat(CONSOLE.received).isEmpty();
  }
}
