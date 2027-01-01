package com.kbi.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The operations, their limits and what a failure means for each. */
class OperationTest {

  @Test
  void limitsAndCallersFollowPrd002() {
    assertThat(Operation.VERIFY_CHIP.limits())
        .isEqualTo(new Limits(Duration.ofSeconds(5), 3, Duration.ofSeconds(12), 40));
    assertThat(Operation.EXTRACT_TEXT.limits())
        .isEqualTo(new Limits(Duration.ofSeconds(10), 2, Duration.ofSeconds(22), 60));
    assertThat(Operation.SEND_SMS.callers()).isEqualTo(Set.of("identity", "notification"));
    assertThat(Operation.FIND_CUSTOMER.callers()).isEqualTo(Set.of("screening", "provisioning"));
  }

  @Test
  void operationThatIsNotSafeToRepeatHasOneAttempt() {
    assertThat(Stream.of(Operation.values()).filter(operation -> !operation.safeToRepeat()))
        .allSatisfy(operation -> assertThat(operation.limits().attempts()).isEqualTo(1))
        .containsExactlyInAnyOrder(
            Operation.SEND_SMS,
            Operation.SEND_EMAIL,
            Operation.CREATE_CUSTOMER,
            Operation.CREATE_ACCOUNT,
            Operation.CLOSE_RECORDS,
            Operation.START_SIGNING);
  }

  @Test
  void everyAdapterHasAnOperationAndEveryIdIsUnique() {
    assertThat(Stream.of(Operation.values()).map(Operation::adapter).distinct())
        .containsExactlyInAnyOrder(Adapter.values());
    assertThat(Stream.of(Operation.values()).map(Operation::id)).doesNotHaveDuplicates();
    assertThat(Stream.of(Adapter.values()).map(Adapter::id))
        .containsExactly(
            "national-id",
            "ekyc-vendor",
            "watchlist",
            "telco",
            "core-banking",
            "e-signature",
            "push",
            "email");
  }

  @Test
  void passingFaultsAreRetriedOnlyWhereRepeatingIsSafe() {
    for (Failure passing :
        List.of(
            Failure.NOT_CONNECTED,
            Failure.TIMEOUT,
            Failure.CONNECTION_LOST,
            Failure.THROTTLED,
            Failure.SERVICE_UNAVAILABLE,
            Failure.GATEWAY)) {
      assertThat(passing.retryable(true)).isTrue();
      assertThat(passing.retryable(false)).isFalse();
    }
    for (Failure lasting :
        List.of(
            Failure.SERVER_ERROR,
            Failure.CONTRACT_BROKEN,
            Failure.REFUSED_CREDENTIAL,
            Failure.REJECTED,
            Failure.STALE_DATA)) {
      assertThat(lasting.retryable(true)).isFalse();
    }
  }

  @Test
  void unsafeOperationWhoseProviderMayHaveActedIsUnknown() {
    assertThat(Failure.TIMEOUT.outcome(false)).isEqualTo(Outcome.OUTCOME_UNKNOWN);
    assertThat(Failure.THROTTLED.outcome(false)).isEqualTo(Outcome.OUTCOME_UNKNOWN);
    assertThat(Failure.CONTRACT_BROKEN.outcome(false)).isEqualTo(Outcome.OUTCOME_UNKNOWN);
    assertThat(Failure.NOT_CONNECTED.outcome(false)).isEqualTo(Outcome.UNAVAILABLE);
    assertThat(Failure.REFUSED_CREDENTIAL.outcome(false)).isEqualTo(Outcome.UNAVAILABLE);
    assertThat(Failure.TIMEOUT.outcome(true)).isEqualTo(Outcome.UNAVAILABLE);
    assertThat(Failure.REJECTED.outcome(false)).isEqualTo(Outcome.INVALID_REQUEST);
    assertThat(Failure.REJECTED.countsForBreaker()).isFalse();
    assertThat(Failure.SERVER_ERROR.countsForBreaker()).isTrue();
  }

  @Test
  void repliesCarryWhatTheCallerNeeds() {
    var declined = Reply.of(new Answer<String>(true, "p-1", null, List.of("not-found")), 2);
    var succeeded = Reply.of(new Answer<>(false, null, "x", List.of()), 1);
    var failed = Reply.without(Outcome.UNAVAILABLE, "lane-full", 0, Duration.ofSeconds(1));

    assertThat(declined.outcome()).isEqualTo(Outcome.DECLINED);
    assertThat(declined.attempts()).isEqualTo(2);
    assertThat(succeeded.outcome()).isEqualTo(Outcome.SUCCEEDED);
    assertThat(succeeded.result()).isEqualTo("x");
    assertThat(failed.reasonCodes()).containsExactly("lane-full");
    assertThat(new ProviderFailureException(Failure.GATEWAY).getMessage())
        .isEqualTo("the provider call failed: GATEWAY");
  }

  @Test
  void theWaitThatProviderAskedForIsKept() {
    var wait = Duration.ofSeconds(7);

    assertThat(new ProviderFailureException(Failure.THROTTLED, wait).retryAfter()).isEqualTo(wait);
    assertThat(new ProviderFailureException(Failure.THROTTLED).retryAfter()).isNull();
  }
}
