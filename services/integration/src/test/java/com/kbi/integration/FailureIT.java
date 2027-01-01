package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Providers that are slow, broken, refusing or gone, against an instance with short limits and a
 * breaker that judges early.
 */
class FailureIT {
  private static ConfigurableApplicationContext instance;
  private static Api api;

  @BeforeAll
  static void start() {
    var settings = Instances.settings("integration_failures");
    settings.put("integration.lanes.check-sim-owner.attempt-limit", "500ms");
    settings.put("integration.lanes.check-sim-owner.total-limit", "5s");
    settings.put("integration.lanes.send-email.attempt-limit", "500ms");
    settings.put("integration.lanes.send-email.total-limit", "500ms");
    settings.put("integration.lanes.find-customer.concurrency", "1");
    settings.put("integration.lanes.read-identity.total-limit", "1s");
    settings.put("integration.lanes.read-identity.attempt-limit", "700ms");
    // The current credential of the push adapter is refused; the next one is the right one.
    settings.put("integration.adapters.push.credential", "retired");
    settings.put("integration.adapters.push.next-credential", Simulator.CREDENTIAL);
    settings.put("integration.adapters.e-signature.url", "http://localhost:1/e-signature");
    settings.put("integration.adapters.national-id.rate-per-second", "1000");
    instance = Instances.start(settings);
    api = new Api(Instances.port(instance));
  }

  @AfterAll
  static void stop() {
    instance.close();
    Simulator.reset();
  }

  private static Api.Answer call(Stack.Example example, UUID application, String reference) {
    return api.post(
        example.path(), Stack.token(example.caller()), example.body(application, reference));
  }

  private static String reference() {
    return "f-" + UUID.randomUUID();
  }

  private static String outcome(Api.Answer answer) {
    return answer.json().get("outcome").asString();
  }

  @Test
  @Tag("RES-001")
  @Tag("RES-004")
  void passingFaultOfRepeatableOperationIsRetried() {
    String reference = reference();
    Simulator.fault("watchlist/search", 2, Map.of("status", 503, "retryAfter", 1));

    long started = System.nanoTime();

    var answer = call(Stack.SEARCH, UUID.randomUUID(), reference);

    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    assertThat(Simulator.requests(reference)).hasSize(3);
    // Each of the two waits is at least what the provider asked for.
    assertThat(Duration.ofNanos(System.nanoTime() - started))
        .isGreaterThanOrEqualTo(Duration.ofSeconds(2));
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  @Tag("IDEM-005")
  void slowProviderEndsAtTheLimitAndUnsafeOutcomeStaysUnknown() {
    String reference = reference();
    UUID application = UUID.randomUUID();
    Simulator.fault("email/send", 1, Map.of("delayMs", 2000));

    var answer = call(Stack.EMAIL, application, reference);
    var repeated = call(Stack.EMAIL, application, reference);
    var other = call(Stack.EMAIL, UUID.randomUUID(), reference);

    assertThat(answer.status()).as(answer.body()).isEqualTo(504);
    assertThat(outcome(answer)).isEqualTo("OUTCOME_UNKNOWN");
    assertThat(repeated.status()).isEqualTo(504);
    assertThat(repeated.json().get("operationId")).isEqualTo(answer.json().get("operationId"));
    assertThat(other.status()).isEqualTo(409);
    assertThat(Simulator.requests(reference)).hasSize(1);
  }

  @Test
  @Tag("IDEM-001")
  void repeatedUnsafeOperationReturnsTheStoredOutcome() {
    String reference = reference();
    UUID application = UUID.randomUUID();

    var first = call(Stack.ACCOUNT, application, reference);
    var second = call(Stack.ACCOUNT, application, reference);

    assertThat(second.status()).isEqualTo(200);
    assertThat(second.json().get("operationId")).isEqualTo(first.json().get("operationId"));
    assertThat(second.json().get("providerReference"))
        .isEqualTo(first.json().get("providerReference"));
    assertThat(second.json().get("reasonCodes").get(0).asString()).isEqualTo("repeated");
    assertThat(Simulator.requests(reference)).hasSize(1);
  }

  @Test
  @Tag("RES-002")
  @Tag("EXT-006")
  void refusedDataIsAnInvalidRequestAndIsNotRetried() {
    String reference = reference();
    Simulator.fault("watchlist/search", 1, Map.of("status", 400));

    var answer = call(Stack.SEARCH, UUID.randomUUID(), reference);

    assertThat(answer.status()).isEqualTo(422);
    assertThat(Simulator.requests(reference)).hasSize(1);
  }

  @Test
  @Tag("EXT-008")
  @Tag("ERR-003")
  void brokenAnswerIsNeverReadAsSuccess() {
    String search = reference();
    String sms = reference();
    Simulator.fault("watchlist/search", 1, Map.of("malformed", true));
    Simulator.fault("telco/sms", 1, Map.of("malformed", true));

    var safe = call(Stack.SEARCH, UUID.randomUUID(), search);
    var unsafe = call(Stack.SMS, UUID.randomUUID(), sms);

    assertThat(safe.status()).isEqualTo(503);
    assertThat(unsafe.status()).isEqualTo(504);
    assertThat(Simulator.requests(search)).hasSize(1);
  }

  @Test
  @Tag("EXT-006")
  void providerThatCannotBeReachedLeavesNothingUnknown() {
    var answer = call(Stack.SIGNING, UUID.randomUUID(), reference());

    assertThat(answer.status()).as(answer.body()).isEqualTo(503);
    assertThat(outcome(answer)).isEqualTo("UNAVAILABLE");
    assertThat(answer.header("Retry-After")).isNotEmpty();
  }

  @Test
  @Tag("EXT-003")
  void theNextCredentialIsUsedWhenTheCurrentOneIsRefused() {
    String reference = reference();

    var answer = call(Stack.PUSH, UUID.randomUUID(), reference);

    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    var used =
        instance
            .getBean(MeterRegistry.class)
            .find("kbi.integration.credentials.next")
            .tag("adapter", "push")
            .counter();
    assertThat(used.count()).isPositive();
  }

  @Test
  @Tag("RES-007")
  @Tag("ABUSE-02")
  void fullLaneRefusesAtOnceWhileOtherLanesAnswer() {
    Simulator.fault("core-banking/find-customer", 1, Map.of("delayMs", 1500));
    String slow = reference();
    CompletableFuture<Integer> first =
        CompletableFuture.supplyAsync(
            () -> call(Stack.FIND_CUSTOMER, UUID.randomUUID(), slow).status());
    await().atMost(Duration.ofSeconds(5)).until(() -> !Simulator.requests(slow).isEmpty());

    var refused = call(Stack.FIND_CUSTOMER, UUID.randomUUID(), reference());
    var other = call(Stack.SEARCH, UUID.randomUUID(), reference());

    assertThat(refused.status()).isEqualTo(503);
    assertThat(refused.json().get("reasonCodes").get(0).asString()).isEqualTo("lane-full");
    assertThat(other.status()).isEqualTo(200);
    assertThat(first.join()).isEqualTo(200);
  }

  @Test
  void theTotalLimitEndsTheRetries() {
    Simulator.fault("national-id/read-identity", 3, Map.of("delayMs", 900));
    String reference = reference();
    long started = System.nanoTime();

    var answer = call(Stack.IDENTITY, UUID.randomUUID(), reference);

    assertThat(answer.status()).as(answer.body()).isEqualTo(503);
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(2500));
  }

  @Test
  @Tag("RES-003")
  void everyFailureHasOneAuditEntry() {
    UUID application = UUID.randomUUID();
    Simulator.fault("telco/sim-owner", 3, Map.of("delayMs", 800));

    var answer = call(Stack.SIM, application, reference());

    assertThat(answer.status()).isEqualTo(503);
    List<String> events =
        new ArrayList<>(
            Stack.outbox("integration_failures", "integration.audit-recorded.v1", application));
    assertThat(events).hasSize(1);
    assertThat(events.getFirst()).contains("attempts.3").contains("UNAVAILABLE");
  }
}
