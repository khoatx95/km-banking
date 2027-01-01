package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The breaker of a failing provider, against an instance whose breaker judges early. */
class BreakerIT {

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerOpensOnFailuresAndClosesAfterSuccessfulTrials() {
    var settings = Instances.settings("integration_breaker");
    settings.put("integration.breaker.minimum-calls", "4");
    settings.put("integration.breaker.open-for", "2s");
    settings.put("integration.breaker.trial-calls", "2");
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      Simulator.fault("core-banking/find-by-reference", 4, Map.of("status", 500));
      // 500 is not retried: four calls make the breaker judge.
      for (int call = 0; call < 4; call++) {
        assertThat(lookUp(api, "b-" + UUID.randomUUID()).status()).isEqualTo(503);
      }
      String refused = "b-" + UUID.randomUUID();

      var open = lookUp(api, refused);

      assertThat(open.json().get("reasonCodes").get(0).asString()).isEqualTo("breaker-open");
      assertThat(Simulator.requests(refused)).isEmpty();
      await()
          .atMost(Duration.ofSeconds(20))
          .pollInterval(Duration.ofMillis(500))
          .until(() -> lookUp(api, "b-" + UUID.randomUUID()).status() == 200);
      assertThat(lookUp(api, "b-" + UUID.randomUUID()).status()).isEqualTo(200);
    }
  }

  private static Api.Answer lookUp(Api api, String reference) {
    return api.post(
        Stack.FIND_REFERENCE.path(),
        Stack.token(Stack.FIND_REFERENCE.caller()),
        Stack.FIND_REFERENCE.body(UUID.randomUUID(), reference));
  }
}
