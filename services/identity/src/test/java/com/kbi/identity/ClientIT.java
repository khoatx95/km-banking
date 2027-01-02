package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.identity.application.model.Delivery;
import com.kbi.identity.application.port.in.CommandUseCase;
import com.kbi.identity.domain.RefusedException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

/** The calls to the application and integration services, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private static Delivery delivery(UUID application) {
    return new Delivery(UUID.randomUUID(), application, nextSequence());
  }

  private int lookups(UUID application) {
    return others().received("/" + application + "/data").size();
  }

  private void check(UUID application) {
    commands.checkPhoneOwner(delivery(application), UUID.randomUUID());
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsCarryTheTokenAndTheBodyOfTheContract() {
    Applicant applicant = applicant();

    check(applicant.application());

    var asked = others().received("/v1/telco/sim-owner-checks").getLast();
    assertThat(Events.JSON.readTree(asked.body()).get("data").get("identityNumber").asString())
        .isEqualTo("001099000001");
    // The stub answers as the contract of the application service says.
    assertThat(
            Contracts.problems(
                "../../application/api/openapi.yaml",
                "DataVersion",
                Events.JSON.readTree(Others.APPLICANT)))
        .isEmpty();
    var data = others().received("/" + applicant.application() + "/data").getFirst();
    assertThat(data.method()).isEqualTo("GET");
    assertThat(data.headers().get("authorization")).isEqualTo("Bearer service-token");
    var sms = others().received("/v1/telco/sms").getLast();
    assertThat(sms.method()).isEqualTo("POST");
    assertThat(sms.headers().get("content-type")).isEqualTo("application/json");
    var body = Events.JSON.readTree(sms.body());
    assertThat(body.get("reference").asString()).isEqualTo(body.get("applicationId").asString());
    assertThat(body.get("data").get("phoneNumber").asString()).isEqualTo(applicant.number());
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-integration"))
        .anyMatch(call -> call.body().contains("scope=aud-application"));
  }

  @Test
  @Tag("EXT-006")
  @Tag("EXT-008")
  void refusalOrUnreadableAnswerIsNeverReadAsMatch() {
    Applicant applicant = applicant();
    others().owner = "SOMETHING_NEW";

    check(applicant.application());

    assertThat(
            owner()
                .sql("select outcome from phone_owner_check where application_id = :id")
                .param("id", applicant.application())
                .query(String.class)
                .single())
        .isEqualTo("UNAVAILABLE");
    others().failing.put("/data", 404);
    assertThatThrownBy(() -> check(applicant.application())).isInstanceOf(RefusedException.class);
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    Applicant applicant = applicant();
    others().delayed.put("/data", 8000L);
    Instant asked = Instant.now();

    assertThatThrownBy(() -> check(applicant.application())).isInstanceOf(RefusedException.class);

    assertThat(Duration.between(asked, Instant.now())).isLessThan(Duration.ofSeconds(7));
    others().reset();
    check(applicant.application());
    assertThat(events(applicant.application(), "identity.phone-owner-checked.v1")).hasSize(1);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    others().failing.put("/data", 500);
    for (int call = 0; call < 10; call++) {
      assertThatThrownBy(() -> check(application)).isInstanceOf(RefusedException.class);
    }
    int calls = lookups(application);

    assertThatThrownBy(() -> check(application)).isInstanceOf(RefusedException.class);

    assertThat(lookups(application)).isEqualTo(calls);
    others().reset();
    await()
        .atMost(Duration.ofSeconds(30))
        .pollInterval(Duration.ofSeconds(1))
        .ignoreExceptions()
        .untilAsserted(() -> {
          check(application);
          assertThat(lookups(application)).isGreaterThan(calls);
        });
  }

  @Test
  @Tag("RESOURCE-003")
  @Tag("REGR-04")
  void codeWaitsWhileTheMessageCannotBeSentAndIsSentLater() {
    String number = newNumber();
    others().failing.put("/v1/telco/sms", 503);
    Api.Answer asked = sendCode(number);
    assertThat(asked.status()).isEqualTo(201);
    await().atMost(Duration.ofSeconds(10)).until(() -> !others().messagesTo(number).isEmpty());
    others().reset();
    int refused = others().messagesTo(number).size();

    assertThat(codeSentTo(number, refused + 1)).hasSize(6);

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(
                    owner()
                        .sql(
                            "select count(*) from phone_verification where code_cipher is not"
                                + " null and verification_id = :id")
                        .param("id", verificationId(asked))
                        .query(Long.class)
                        .single())
                .isZero());
  }

  @Test
  @Tag("RESOURCE-003")
  void codeThatMayHaveArrivedIsNotSentUnderNewReference() {
    String number = newNumber();
    others().failing.put("/v1/telco/sms", 504);
    assertThat(sendCode(number).status()).isEqualTo(201);

    await().atMost(Duration.ofSeconds(40)).until(() -> others().messagesTo(number).size() >= 2);
    others().reset();

    // The stored outcome stays unknown, so every request names the first attempt.
    assertThat(others().messagesTo(number).stream().distinct()).hasSize(1);
  }
}
