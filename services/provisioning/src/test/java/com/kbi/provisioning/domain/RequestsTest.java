package com.kbi.provisioning.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The rules of one request and of the evidence behind it. */
class RequestsTest {
  private static final Instant NOW = Instant.parse("2026-12-30T08:00:00Z");
  private static final UUID DECISION = UUID.randomUUID();
  private static final String DIGEST = "a".repeat(64);

  private static Command command(@Nullable Instant screened) {
    return new Command(UUID.randomUUID(), DECISION, DIGEST, screened);
  }

  private static Proof proof(
      String decision,
      @Nullable String review,
      @Nullable Instant signed,
      @Nullable Instant voided) {
    return new Proof(
        new Proof.Decision(DECISION, decision, NOW.minusSeconds(60)),
        review == null ? null : new Proof.Review(review, NOW.minusSeconds(30)),
        new Proof.Signature(DIGEST, signed, voided));
  }

  // PRD-001 AC-015
  @Test
  void provisioningNeedsApprovalSignatureAndScreeningWithinOneDay() {
    Command command = command(NOW.minus(Proof.SCREENING_FRESH));

    assertThat(proof("APPROVE", null, NOW, null).missing(command, NOW)).isEmpty();
    assertThat(proof("REVIEW", "APPROVE", NOW, null).missing(command, NOW)).isEmpty();
    assertThat(proof("REVIEW", "REJECT", NOW, null).missing(command, NOW)).contains("not-approved");
    assertThat(proof("REJECT", "APPROVE", NOW, null).missing(command, NOW))
        .contains("not-approved");
    assertThat(Proof.NONE.missing(command, NOW)).contains("not-approved");
    assertThat(proof("APPROVE", null, null, null).missing(command, NOW))
        .contains("terms-not-signed");
    assertThat(proof("APPROVE", null, NOW, NOW).missing(command, NOW)).contains("terms-not-signed");
    assertThat(proof("APPROVE", null, NOW, NOW.minusSeconds(1)).missing(command, NOW)).isEmpty();
    assertThat(proof("APPROVE", null, NOW, null).missing(command, NOW.plusSeconds(1)))
        .contains("screening-outdated");
    assertThat(proof("APPROVE", null, NOW, null).missing(command(null), NOW))
        .contains("screening-outdated");
  }

  @Test
  void newCommandStartsNewCountAndTheSameOneKeepsIt() {
    Command command = command(NOW);
    var request = ProvisioningRequest.open(UUID.randomUUID(), command);
    for (int attempt = 0; attempt < ProvisioningRequest.MAX_TRIES; attempt++) {
      assertThat(request.spent()).isFalse();
      request = request.held(NOW).released(BankRecords.NONE, false, NOW);
    }
    assertThat(request.spent()).isTrue();
    var exhausted = request.in(RequestState.EXHAUSTED);

    assertThat(exhausted.received(command)).isSameAs(exhausted);
    var retried = exhausted.received(command(NOW));
    assertThat(retried.state()).isEqualTo(RequestState.OPEN);
    assertThat(retried.progress().tries()).isZero();
    assertThat(retried.progress().attempts()).isEqualTo(5);
  }

  @Test
  void runningTryAndAnUnansweredCreationMakeTheNextOneWait() {
    var request = ProvisioningRequest.open(UUID.randomUUID(), command(NOW));

    assertThat(request.waiting(NOW)).isFalse();
    assertThat(request.held(NOW).waiting(NOW)).isTrue();
    assertThat(request.held(NOW).waiting(NOW.plus(ProvisioningRequest.HOLD))).isFalse();
    var unanswered = request.held(NOW).released(BankRecords.NONE, true, NOW);
    assertThat(unanswered.waiting(NOW.plus(ProvisioningRequest.COOLING).minusSeconds(1))).isTrue();
    assertThat(unanswered.waiting(NOW.plus(ProvisioningRequest.COOLING))).isFalse();
    assertThat(request.held(NOW).released(BankRecords.NONE, false, NOW).waiting(NOW)).isFalse();
  }

  @Test
  void whatWasFoundOnceIsKept() {
    var known = new BankRecords("CUST-1", null);

    var kept = new BankRecords(null, "ACC-1").or(known);

    assertThat(kept).isEqualTo(new BankRecords("CUST-1", "ACC-1"));
    assertThat(kept.any()).isTrue();
    assertThat(BankRecords.NONE.any()).isFalse();
  }

  @Test
  void eachPublishedEventHasTheNextNumber() {
    var request = ProvisioningRequest.open(UUID.randomUUID(), command(NOW));

    assertThat(request.announced().announced().progress().published()).isEqualTo(2);
  }

  @Test
  void dataOfThePersonIsNotWrittenByToString() {
    var applicant = new Applicant("Nguyễn Văn A", LocalDate.EPOCH, "001090000001", "Hà Nội");

    assertThat(applicant).hasToString("Applicant[]");
  }
}
