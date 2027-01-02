package com.kbi.provisioning;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Opening and closing accounts (PRD-001 FR-035 to FR-037, AC-015, AC-018, AC-022). */
class ProvisioningIT extends Stack {
  @AfterEach
  void repair() {
    others().reset();
  }

  private long created(Applicant applicant, String operation) {
    return others().bank(operation, applicant.application()).size();
  }

  // PRD-001 AC-018
  @Test
  void anApprovedAndSignedApplicationGetsOneCustomerAndOneAccount() {
    Applicant applicant = approved();

    final UUID command = provision(applicant);

    var records = others().records.get(applicant.application().toString());
    assertThat(records.customer()).isEqualTo(others().customers.get(applicant.identityNumber()));
    assertThat(records.account()).isNotNull();
    assertThat(newest(applicant.application(), CREATED_TOPIC).get("commandId").asString())
        .isEqualTo(command.toString());
    assertThat(state(applicant.application())).isEqualTo("COMPLETED");
    assertThat(tries(applicant.application())).containsExactly("account-created");
    assertThat(audited(applicant.application())).containsExactly("account-opening-tried");
  }

  // PRD-001 AC-018
  @Test
  void anExistingCustomerGetsNoSecondCustomerRecord() {
    Applicant applicant = approved();
    others().customers.put(applicant.identityNumber(), "CUST-before");

    provision(applicant);

    assertThat(others().records.get(applicant.application().toString()).customer())
        .isEqualTo("CUST-before");
    assertThat(created(applicant, "customers")).isZero();
    assertThat(created(applicant, "accounts")).isEqualTo(1);
  }

  // PRD-001 AC-022
  @Test
  void afterLostAnswerTheRecordIsFoundAndNotCreatedAgain() {
    Applicant applicant = approved();
    others().lost.add("/v1/core-banking/customers");
    final UUID command = provision(applicant);
    assertThat(events(applicant.application(), CREATED_TOPIC)).isEmpty();
    others().reset();

    // Within 60 seconds of the unanswered creation, nothing is looked up or created.
    publish(REQUESTED, request(applicant, command));
    assertThat(tries(applicant.application())).containsExactly("unavailable");
    deliver(applicant, command);

    assertThat(created(applicant, "customers")).isEqualTo(1);
    assertThat(created(applicant, "reference-searches")).isEqualTo(2);
    assertThat(tries(applicant.application())).containsExactly("unavailable", "account-created");
    assertThat(events(applicant.application(), CREATED_TOPIC)).hasSize(1);
  }

  // PRD-001 AC-015
  @Test
  void withoutApprovalSignedTermsOrFreshScreeningNothingIsCreated() {
    Applicant unapproved = newcomer();
    publish(SIGNED, signed(unapproved, DIGEST));
    Applicant referred = newcomer();
    publish(DECIDED, decision(referred, "REVIEW"));
    publish(SIGNED, signed(referred, DIGEST));
    Applicant unsigned = newcomer();
    publish(DECIDED, decision(unsigned, "APPROVE"));
    final Applicant otherTerms = approved();
    final Applicant voidedTerms = approved();
    publish(VOIDED, voided(voidedTerms));
    final Applicant stale = approved();

    provision(unapproved);
    provision(referred);
    provision(unsigned);
    publish(REQUESTED, request(otherTerms, UUID.randomUUID(), "b".repeat(64), Instant.now()));
    provision(voidedTerms);
    publish(
        REQUESTED,
        request(stale, UUID.randomUUID(), DIGEST, Instant.now().minus(Duration.ofHours(25))));

    assertThat(tries(unapproved.application())).containsExactly("not-approved");
    assertThat(tries(referred.application())).containsExactly("not-approved");
    assertThat(tries(unsigned.application())).containsExactly("terms-not-signed");
    assertThat(tries(otherTerms.application())).containsExactly("terms-not-signed");
    assertThat(tries(voidedTerms.application())).containsExactly("terms-not-signed");
    assertThat(tries(stale.application())).containsExactly("screening-outdated");
    for (Applicant applicant :
        new Applicant[] {unapproved, referred, unsigned, otherTerms, voidedTerms, stale}) {
      assertThat(others().records).doesNotContainKey(applicant.application().toString());
    }
  }

  @Test
  void theApprovalOfTwoReviewersCountsAfterTheirReferral() {
    Applicant applicant = newcomer();
    publish(DECIDED, decision(applicant, "REVIEW"));
    publish(REVIEWED, reviewed(applicant, "APPROVE"));
    publish(SIGNED, signed(applicant, DIGEST));

    provision(applicant);

    assertThat(state(applicant.application())).isEqualTo("COMPLETED");
  }

  @Test
  @Tag("REGR-04")
  void afterTheCoreBankWasAwayTheRecordIsCreatedUnderNewReference() {
    Applicant applicant = approved();
    others().failing.put("/v1/core-banking/customers", 503);
    final UUID command = provision(applicant);
    assertThat(tries(applicant.application())).containsExactly("unavailable");
    others().reset();

    deliver(applicant, command);

    assertThat(state(applicant.application())).isEqualTo("COMPLETED");
    assertThat(
            others().bank("customers", applicant.application()).stream()
                .map(Others.Request::body)
                .distinct())
        .hasSize(2);
  }

  @Test
  void afterFiveFailedTriesTheExhaustionIsReportedUntilAnOperatorRetries() {
    Applicant applicant = approved();
    others().failing.put("/v1/core-banking/reference-searches", 503);
    final UUID command = provision(applicant);
    for (int again = 0; again < 3; again++) {
      deliver(applicant, command);
    }
    assertThat(events(applicant.application(), EXHAUSTED_TOPIC)).isEmpty();

    deliver(applicant, command);

    var exhausted = newest(applicant.application(), EXHAUSTED_TOPIC);
    assertThat(exhausted.get("commandId").asString()).isEqualTo(command.toString());
    assertThat(exhausted.get("reasonCodes").get(0).asString()).isEqualTo("unavailable");
    assertThat(state(applicant.application())).isEqualTo("EXHAUSTED");
    others().reset();
    // The stored result answers the same command again; no sixth try is made.
    deliver(applicant, command);
    assertThat(events(applicant.application(), EXHAUSTED_TOPIC)).hasSize(2);
    assertThat(tries(applicant.application())).hasSize(5);

    provision(applicant);

    assertThat(state(applicant.application())).isEqualTo("COMPLETED");
    assertThat(tries(applicant.application())).hasSize(6).endsWith("account-created");
  }

  @Test
  @Tag("IDEM-001")
  void completedAccountIsAnnouncedAgainWithoutAnotherCall() {
    Applicant applicant = approved();
    provision(applicant);
    int calls = others().bank("", applicant.application()).size();

    UUID retry = provision(applicant);

    assertThat(newest(applicant.application(), CREATED_TOPIC).get("commandId").asString())
        .isEqualTo(retry.toString());
    assertThat(others().bank("", applicant.application())).hasSize(calls);
  }

  @Test
  void refusalOfTheCoreBankAndMissingDataAreFailedTries() {
    Applicant declined = approved();
    others().declined.add("/v1/core-banking/customers");
    provision(declined);
    others().reset();
    Applicant refused = approved();
    others().failing.put("/v1/core-banking/customers", 422);
    provision(refused);
    others().reset();
    Applicant unknown = approved();
    others().data.remove(unknown.application().toString());
    provision(unknown);
    Applicant incomplete = approved();
    others().data.put(incomplete.application().toString(), "{\"version\":1,\"values\":{}}");
    provision(incomplete);

    assertThat(tries(declined.application())).containsExactly("declined");
    assertThat(tries(refused.application())).containsExactly("unreadable");
    assertThat(tries(unknown.application())).containsExactly("unknown");
    assertThat(tries(incomplete.application())).containsExactly("unreadable");
  }

  @Test
  void abandonedApplicationHasItsAccountClosedOnce() {
    Applicant applicant = approved();
    provision(applicant);
    final UUID command = UUID.randomUUID();

    publish(CLOSURE, closure(applicant.application(), command));

    assertThat(others().records.get(applicant.application().toString()).closed()).isTrue();
    var closed = newest(applicant.application(), CLOSED_TOPIC);
    assertThat(closed.get("commandId").asString()).isEqualTo(command.toString());
    assertThat(closed.has("closedOn")).isTrue();
    assertThat(state(applicant.application())).isEqualTo("CLOSED");
    publish(CLOSURE, closure(applicant.application(), command));
    assertThat(events(applicant.application(), CLOSED_TOPIC)).hasSize(2);
    assertThat(created(applicant, "closures")).isEqualTo(1);
    // A provisioning command that comes late creates nothing.
    provision(applicant);
    assertThat(events(applicant.application(), CREATED_TOPIC)).hasSize(1);
  }

  @Test
  void closureWithNothingToUndoSucceedsWithoutClosing() {
    Applicant applicant = newcomer();

    publish(CLOSURE, closure(applicant.application(), UUID.randomUUID()));

    assertThat(events(applicant.application(), CLOSED_TOPIC)).hasSize(1);
    assertThat(created(applicant, "closures")).isZero();
    assertThat(state(applicant.application())).isEqualTo("CLOSED");
  }

  @Test
  void failedClosureIsNotAnsweredAndTheNextCommandCloses() {
    Applicant applicant = approved();
    provision(applicant);
    final UUID command = UUID.randomUUID();
    others().failing.put("/v1/core-banking/closures", 503);

    publish(CLOSURE, closure(applicant.application(), command));

    assertThat(events(applicant.application(), CLOSED_TOPIC)).isEmpty();
    assertThat(state(applicant.application())).isEqualTo("CLOSING");
    others().reset();
    publish(CLOSURE, closure(applicant.application(), command));
    assertThat(events(applicant.application(), CLOSED_TOPIC)).hasSize(1);
  }

  @Test
  void closureWaitsForTheUnansweredCreationAndStopsFurtherOnes() {
    Applicant applicant = approved();
    others().lost.add("/v1/core-banking/customers");
    final UUID command = provision(applicant);
    others().reset();
    UUID closing = UUID.randomUUID();

    publish(CLOSURE, closure(applicant.application(), closing));

    assertThat(events(applicant.application(), CLOSED_TOPIC)).isEmpty();
    deliver(applicant, command);
    assertThat(created(applicant, "accounts")).isZero();
    letWaitingEnd(applicant.application());
    publish(CLOSURE, closure(applicant.application(), closing));
    assertThat(events(applicant.application(), CLOSED_TOPIC)).hasSize(1);
    assertThat(created(applicant, "closures")).isEqualTo(1);
  }
}
