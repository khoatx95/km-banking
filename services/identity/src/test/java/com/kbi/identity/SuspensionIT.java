package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Stopping the credentials of a customer (PRD-005 FR-001 to FR-004). */
class SuspensionIT extends Stack {
  private static final String SUSPENDED = "identity.credentials-suspended.v1";

  private List<String> causes(UUID application) {
    return owner()
        .sql(
            "select cause from credential_suspension where application_id = :id and ended_at is"
                + " null order by cause")
        .param("id", application)
        .query(String.class)
        .list();
  }

  private long subjects() {
    return owner().sql("select count(*) from subject").query(Long.class).single();
  }

  private static String reason(Api.Answer answer) {
    return answer.json().get("reason").asString();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void suspendedCredentialsGetNoChallengeTokenOrAuthentication() {
    Applicant applicant = completed();
    UUID application = applicant.application();
    assertThat(authentication(application, applicant.phone(), 1)).isEqualTo("ACCEPTED");
    final var stepChallenge = challenge(application).json();
    final var authenticationChallenge = authenticationChallenge(application).json();

    var suspended = suspendOwn(recoveryVerified(applicant.number()), "suspend-1");

    assertThat(suspended.status()).as(suspended.body()).isEqualTo(204);
    assertThat(causes(application)).containsExactly("CUSTOMER");
    assertThat(challenge(application).status()).isEqualTo(404);
    assertThat(authenticationChallenge(application).status()).isEqualTo(404);
    // Challenges that were given before count no longer.
    var token =
        stepToken(
            application,
            stepChallenge.get("challengeId").asString(),
            applicant.phone().sign(stepChallenge.get("challenge").asString()));
    assertThat(token.status()).isEqualTo(404);
    String value = authenticationChallenge.get("challenge").asString();
    var authentication =
        authenticate(
            application,
            authenticationChallenge.get("challengeId").asString(),
            applicant.phone().sign(value),
            applicant.phone().authenticate(value, Settings.ORIGIN, true, 2));
    assertThat(authentication.status()).isEqualTo(404);
    var published = events(application, SUSPENDED);
    assertThat(published).hasSize(1);
    var event = Events.JSON.readTree(published.getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "CredentialsSuspended", event)).isEmpty();
    assertThat(event.get("data").get("cause").asString()).isEqualTo("CUSTOMER");
    assertThat(audited(application)).contains("credentials-suspended");
  }

  @Test
  @Tag("IDEM-001")
  @Tag("FLOW-007")
  void repeatGetsTheFirstResponseAndAnotherRequestNeedsLiveProof() {
    Applicant applicant = completed();
    UUID verification = recoveryVerified(applicant.number());
    assertThat(suspendOwn(verification, "suspend-1").status()).isEqualTo(204);
    owner()
        .sql(
            "update phone_verification set confirmed_at = confirmed_at - interval '30 minutes'"
                + " where verification_id = :id")
        .param("id", verification)
        .update();

    assertThat(suspendOwn(verification, "suspend-1").status()).isEqualTo(204);
    var late = suspendOwn(verification, "suspend-2");
    assertThat(late.status()).isEqualTo(409);
    assertThat(reason(late)).isEqualTo("NOT_VERIFIED");
    assertThat(events(applicant.application(), SUSPENDED)).hasSize(1);
    assertThat(suspendOwn(verification, null).status()).isEqualTo(400);
  }

  @Test
  @Tag("FLOW-002")
  void numberWithoutOpenAccountHasNothingToSuspendAndCreatesNoCustomer() {
    String unknown = newNumber();
    long before = subjects();

    var answer = suspendOwn(recoveryVerified(unknown), "suspend-1");

    assertThat(answer.status()).isEqualTo(404);
    assertThat(reason(answer)).isEqualTo("NO_ACCOUNT");
    assertThat(subjects()).isEqualTo(before);
    // An application that did not complete is no open account.
    Applicant registered = registered();
    var early = suspendOwn(recoveryVerified(registered.number()), "suspend-1");
    assertThat(reason(early)).isEqualTo("NO_ACCOUNT");
    assertThat(causes(registered.application())).isEmpty();
  }

  @Test
  @Tag("FLOW-002")
  void verificationServesOnePurpose() {
    String number = newNumber();
    UUID recovery = recoveryVerified(number);
    UUID onboarding = verificationId(sendCode(number));

    assertThat(api().get("/v1/phone-verifications/" + recovery, onboarding()).status())
        .isEqualTo(404);
    assertThat(attempt(recovery, "000000").status()).isEqualTo(404);
    assertThat(recoveryAttempt(onboarding, "000000").status()).isEqualTo(404);
    assertThat(suspendOwn(onboarding, "suspend-1").status()).isEqualTo(404);
    var unconfirmed = verificationId(sendRecoveryCode(newNumber()));
    assertThat(reason(suspendOwn(unconfirmed, "suspend-1"))).isEqualTo("NOT_VERIFIED");
  }

  @Test
  @Tag("ABUSE-01")
  void theCodesOfBothPurposesShareOneLimitAndTheTextSaysWhatTheyAreFor() {
    String number = newNumber();
    for (int sent = 1; sent <= 3; sent++) {
      assertThat(sendCode(number).status()).isEqualTo(201);
      codeSentTo(number, sent);
    }
    recoveryVerified(number);
    assertThat(sendRecoveryCode(number).status()).isEqualTo(201);

    assertThat(sendRecoveryCode(number).status()).isEqualTo(429);
    assertThat(sendCode(number).status()).isEqualTo(429);
    assertThat(others().messagesTo(number)).anyMatch(body -> body.contains("khoi phuc tai khoan"));
  }

  @Test
  @Tag("FLOW-003")
  @Tag("AUDIT-01")
  void supportSuspendsByNumberAndLearnsOnlyWhetherThereIsAnAccount() {
    Applicant applicant = completed();

    var done = suspendByNumber(support(), applicant.number(), "STOLEN_DEVICE");
    var again = suspendByNumber(support(), applicant.number(), "STOLEN_DEVICE");
    var none = suspendByNumber(support(), newNumber(), "LOST_DEVICE");

    assertThat(done.status()).as(done.body()).isEqualTo(200);
    assertThat(done.body()).isEqualTo("{\"outcome\":\"DONE\"}");
    assertThat(again.body()).isEqualTo(done.body());
    assertThat(none.body()).isEqualTo("{\"outcome\":\"NO_ACCOUNT\"}");
    assertThat(causes(applicant.application())).containsExactly("SUPPORT");
    assertThat(events(applicant.application(), SUSPENDED)).hasSize(1);
    assertThat(events(applicant.application(), "identity.audit-recorded.v1"))
        .filteredOn(event -> event.contains("credentials-suspension-requested"))
        .hasSize(2)
        .allMatch(event -> event.contains("\"actor\":\"sam\""))
        .allMatch(event -> event.contains("stolen-device"));
    assertThat(challenge(applicant.application()).status()).isEqualTo(404);
  }

  @Test
  @Tag("FLOW-007")
  void theCausesAreIndependentAndEveryAccountOfTheNumberIsCovered() {
    Applicant first = completed();
    // A second account of the same customer, which onboarding allows after a completed one.
    var second = new Applicant(UUID.randomUUID(), first.subject(), first.number(), new Phone());
    bind(second.application(), second.subject(), second.phone().deviceKey());
    var credential =
        second.phone().register(passkeyChallenge(second.application()), Settings.ORIGIN, true);
    register(second.application(), credential);
    publish(STATUS, statusChanged(second.application(), "COMPLETED", nextSequence()));

    suspendOwn(recoveryVerified(first.number()), "suspend-1");
    suspendByNumber(support(), first.number(), "CUSTOMER_REQUEST");

    assertThat(causes(first.application())).containsExactly("CUSTOMER", "SUPPORT");
    assertThat(causes(second.application())).containsExactly("CUSTOMER", "SUPPORT");
  }

  @Test
  @Tag("FLOW-002")
  void closedAccountIsNotSuspended() {
    Applicant applicant = completed();
    publish(CLOSED_TOPIC, closed(applicant.application(), "2026-12-01"));

    var answer = suspendByNumber(support(), applicant.number(), "LOST_DEVICE");

    assertThat(answer.body()).isEqualTo("{\"outcome\":\"NO_ACCOUNT\"}");
    assertThat(causes(applicant.application())).isEmpty();
  }

  @Test
  @Tag("CON-003")
  void erasureTakesTheSuspensionsWithTheApplication() {
    Applicant applicant = completed();
    suspendByNumber(support(), applicant.number(), "LOST_DEVICE");
    owner()
        .sql(
            "update retention_state set closed_ends_at = now() - interval '1 day' where"
                + " application_id = :id")
        .param("id", applicant.application())
        .update();

    Boolean erased =
        runtime()
            .sql("select erase_application(:id)")
            .param("id", applicant.application())
            .query(Boolean.class)
            .single();

    // A row of retention_state exists once the application has completed and closed.
    assertThat(erased).isTrue();
    assertThat(rows("credential_suspension", applicant.application())).isZero();
    assertThat(rows("device_binding", applicant.application())).isZero();
  }
}
