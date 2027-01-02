package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The check of an authentication with the passkey and the device key (PRD-005 FR-022). */
class AuthenticationIT extends Stack {
  /** What one check is made of; each test spoils one part. */
  private record Proof(String challengeId, String signature, String assertion) {}

  private Proof proof(Applicant applicant, int counter) {
    var challenge = authenticationChallenge(applicant.application()).json();
    String value = challenge.get("challenge").asString();
    return new Proof(
        challenge.get("challengeId").asString(),
        applicant.phone().sign(value),
        applicant.phone().authenticate(value, Settings.ORIGIN, true, counter));
  }

  private String outcome(UUID application, Proof proof) {
    var answer =
        authenticate(application, proof.challengeId(), proof.signature(), proof.assertion());
    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    assertThat(Contracts.problems("openapi.yaml", "AuthenticationOutcome", answer.json()))
        .isEmpty();
    return answer.json().get("outcome").asString();
  }

  private long signCount(UUID application) {
    return owner()
        .sql("select sign_count from credential where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("CONTRACT-001")
  void bothKeysOverOneChallengeAreAcceptedOnce() {
    Applicant applicant = completed();
    var challenge = authenticationChallenge(applicant.application());
    assertThat(challenge.status()).isEqualTo(201);
    assertThat(Contracts.problems("openapi.yaml", "Challenge", challenge.json())).isEmpty();
    Proof proof = proof(applicant, 3);

    assertThat(outcome(applicant.application(), proof)).isEqualTo("ACCEPTED");
    assertThat(outcome(applicant.application(), proof)).isEqualTo("REFUSED");
    assertThat(signCount(applicant.application())).isEqualTo(3);
    assertThat(audited(applicant.application())).contains("authentication-checked");
  }

  @Test
  @Tag("FLOW-002")
  void oneKeyAloneOrAnotherPhoneIsRefused() {
    Applicant applicant = completed();
    Applicant other = completed();
    UUID application = applicant.application();
    var challenge = authenticationChallenge(application).json();
    String value = challenge.get("challenge").asString();
    String wrongSignature = other.phone().sign(value);
    String assertion = applicant.phone().authenticate(value, Settings.ORIGIN, true, 1);
    var wrongDevice = new Proof(challenge.get("challengeId").asString(), wrongSignature, assertion);
    assertThat(outcome(application, wrongDevice)).isEqualTo("REFUSED");

    Proof own = proof(applicant, 1);
    String foreign = proof(other, 1).assertion();
    assertThat(outcome(application, new Proof(own.challengeId(), own.signature(), foreign)))
        .isEqualTo("REFUSED");
    assertThat(signCount(application)).isZero();
  }

  @Test
  @Tag("FLOW-002")
  void passkeyWithoutUserVerificationFromAnotherOriginOrWithAnOldCounterIsRefused() {
    Applicant applicant = completed();
    UUID application = applicant.application();
    assertThat(outcome(application, proof(applicant, 5))).isEqualTo("ACCEPTED");

    for (int index = 0; index < 2; index++) {
      var challenge = authenticationChallenge(application).json();
      String value = challenge.get("challenge").asString();
      String assertion =
          index == 0
              ? applicant.phone().authenticate(value, Settings.ORIGIN, false, 6)
              : applicant.phone().authenticate(value, "https://evil.example", true, 6);
      var spoiled =
          new Proof(
              challenge.get("challengeId").asString(), applicant.phone().sign(value), assertion);
      assertThat(outcome(application, spoiled)).isEqualTo("REFUSED");
    }
    assertThat(outcome(application, proof(applicant, 5))).isEqualTo("REFUSED");
    assertThat(signCount(application)).isEqualTo(5);
  }

  @Test
  @Tag("FLOW-002")
  void passkeyThatIsNotActiveAndChallengeOfAnotherPurposeAreRefused() {
    Applicant early = registered();
    assertThat(outcome(early.application(), proof(early, 1))).isEqualTo("REFUSED");
    Applicant applicant = completed();
    var step = challenge(applicant.application()).json();
    String value = step.get("challenge").asString();
    var misused =
        new Proof(
            step.get("challengeId").asString(),
            applicant.phone().sign(value),
            applicant.phone().authenticate(value, Settings.ORIGIN, true, 1));

    assertThat(outcome(applicant.application(), misused)).isEqualTo("REFUSED");
    assertThat(authenticationChallenge(UUID.randomUUID()).status()).isEqualTo(404);
  }
}
