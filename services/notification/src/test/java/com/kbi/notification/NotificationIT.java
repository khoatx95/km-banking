package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Messages from the statuses of onboarding to the providers (PRD-001 FR-038 and FR-039). */
class NotificationIT extends Stack {
  private static final Pattern UUID_TEXT =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  @AfterEach
  void repair() {
    others().reset();
  }

  private void pushTarget(Applicant applicant, String token) {
    var stored =
        api()
            .send(
                "PUT",
                "/v1/applications/" + applicant.application() + "/push-target",
                step(applicant.application()),
                "{\"deviceToken\":\"" + token + "\"}",
                "application/json");
    assertThat(stored.status()).as(stored.body()).isEqualTo(204);
  }

  private int confirm(Applicant applicant, UUID message) {
    return api()
        .post(
            "/v1/applications/" + applicant.application() + "/messages/" + message + "/receipt",
            step(applicant.application()),
            "")
        .status();
  }

  // PRD-001 AC-028
  @Test
  void withoutReceiptThePushIsFollowedByOneSmsAfterFiveMinutes() {
    Applicant applicant = applicant();
    pushTarget(applicant, "device-one");

    changes(applicant.application(), "SIGNING_PENDING");
    dispatch();

    var push = others().sent(PUSH, applicant.application());
    assertThat(push).hasSize(1);
    assertThat(push.getFirst().body())
        .contains("device-one")
        .contains(message(applicant.application()).toString());
    assertThat(others().sent(SMS, applicant.application())).isEmpty();
    assertThat(
            owner()
                .sql(
                    "select extract(epoch from a.due_at - m.created_at)::int from delivery_attempt"
                        + " a join message m on m.id = a.message_id where a.channel = 'SMS' and"
                        + " m.application_id = :id")
                .param("id", applicant.application())
                .query(Integer.class)
                .single())
        .isEqualTo(300);

    letDue(applicant.application());
    dispatch();
    letDue(applicant.application());
    dispatch();

    assertThat(others().sent(SMS, applicant.application()))
        .hasSize(1)
        .allMatch(call -> call.body().contains(applicant.phone()));
    assertThat(others().sent(EMAIL, applicant.application())).isEmpty();
    assertThat(tries(applicant.application(), "SMS")).containsExactly("SENT");
  }

  // PRD-001 AC-028
  @Test
  void confirmedPushSendsNoSms() {
    Applicant applicant = applicant();
    pushTarget(applicant, "device-two");
    changes(applicant.application(), "SIGNING_PENDING");
    dispatch();

    assertThat(confirm(applicant, message(applicant.application()))).isEqualTo(204);
    letDue(applicant.application());
    dispatch();

    assertThat(others().sent(SMS, applicant.application())).isEmpty();
    assertThat(tries(applicant.application(), "SMS")).containsExactly("RECEIVED");
  }

  @Test
  void theEndOfAnApplicationIsAlsoToldByEmail() {
    Applicant applicant = applicant();
    pushTarget(applicant, "device-three");

    changes(applicant.application(), "COMPLETED");
    dispatchToTheEnd(applicant.application());

    assertThat(others().sent(EMAIL, applicant.application()))
        .hasSize(1)
        .allMatch(call -> call.body().contains(applicant.email()));
    assertThat(others().sent(PUSH, applicant.application())).hasSize(1);
    assertThat(others().sent(SMS, applicant.application())).hasSize(1);
    assertThat(events(applicant.application(), SENT_TOPIC)).hasSize(3);
    assertThat(audited(applicant.application()))
        .containsExactly("message-tried", "message-tried", "message-tried");
  }

  @Test
  void withoutDeviceNumberOrAddressTheChannelIsLeftOut() {
    Applicant applicant = applicant();
    others().phones.remove(applicant.application().toString());
    others().emails.remove(applicant.application().toString());

    changes(applicant.application(), "CANCELLED");
    dispatchToTheEnd(applicant.application());

    for (String channel : new String[] {"PUSH", "SMS", "EMAIL"}) {
      assertThat(tries(applicant.application(), channel)).containsExactly("NO_TARGET");
    }
    assertThat(others().sent(PUSH, applicant.application())).isEmpty();
  }

  @Test
  void draftThatCameBackAsksForActionAndTheFirstOneDoesNot() {
    Applicant applicant = applicant();

    changes(applicant.application(), "DRAFT");
    changes(applicant.application(), "EKYC_PENDING");
    assertThat(rows("message", applicant.application())).isZero();

    changes(applicant.application(), "DRAFT");

    assertThat(
            owner()
                .sql("select kind from message where application_id = :id")
                .param("id", applicant.application())
                .query(String.class)
                .list())
        .containsExactly("INFORMATION_REQUIRED");
  }

  // PRD-001 AC-023
  @Test
  void failingChannelsAreTriedThreeTimesAndHoldNothingUp() {
    Applicant applicant = applicant();
    pushTarget(applicant, "device-four");
    others().failing.put("/v1/push/", 503);
    others().failing.put("/v1/telco/", 503);
    others().failing.put("/v1/email/", 503);

    changes(applicant.application(), "REJECTED");
    dispatchToTheEnd(applicant.application());

    for (String channel : new String[] {"PUSH", "SMS", "EMAIL"}) {
      assertThat(tries(applicant.application(), channel))
          .containsExactly("UNAVAILABLE", "UNAVAILABLE", "UNAVAILABLE");
    }
    assertThat(events(applicant.application(), SENT_TOPIC)).isEmpty();
    others().reset();
    // The next change of the same application is still planned and sent.
    changes(applicant.application(), "CANCELLED");
    dispatch();
    assertThat(others().sent(EMAIL, applicant.application()).getLast().body())
        .contains("cancelled");
  }

  // PRD-001 AC-023
  @Test
  @Tag("REGR-04")
  void smsAndEmailLeaveAfterTheProviderCameBack() {
    Applicant applicant = applicant();
    others().failing.put("/v1/telco/", 503);
    others().failing.put("/v1/email/", 503);
    changes(applicant.application(), "REJECTED");
    letDue(applicant.application());
    dispatch();
    others().reset();

    dispatchToTheEnd(applicant.application());

    assertThat(tries(applicant.application(), "SMS")).containsExactly("UNAVAILABLE", "SENT");
    assertThat(tries(applicant.application(), "EMAIL")).containsExactly("UNAVAILABLE", "SENT");
  }

  @Test
  @Tag("RES-005")
  void oneFailingChannelDoesNotStopTheOthers() {
    others().failing.put("/v1/push/", 503);
    for (int number = 0; number < 12; number++) {
      Applicant applicant = applicant();
      pushTarget(applicant, "device");
      changes(applicant.application(), "SIGNING_PENDING");
    }
    dispatch();

    Applicant applicant = applicant();
    changes(applicant.application(), "COMPLETED");
    dispatch();

    assertThat(tries(applicant.application(), "EMAIL")).containsExactly("SENT");
  }

  @Test
  void anUnknownOutcomeRepeatsOnlyThePushAndRefusalRepeatsNothing() {
    Applicant applicant = applicant();
    pushTarget(applicant, "device-five");
    others().failing.put("/v1/push/", 504);
    others().failing.put("/v1/telco/", 504);
    others().failing.put("/v1/email/", 422);

    changes(applicant.application(), "FAILED");
    dispatchToTheEnd(applicant.application());

    assertThat(tries(applicant.application(), "PUSH")).hasSize(3).containsOnly("UNKNOWN_OUTCOME");
    assertThat(tries(applicant.application(), "SMS")).containsExactly("UNKNOWN_OUTCOME");
    assertThat(tries(applicant.application(), "EMAIL")).containsExactly("REFUSED");
  }

  @Test
  void declinedMessageIsRefused() {
    Applicant applicant = applicant();
    pushTarget(applicant, "device-six");
    others().declined.add("/v1/push/");

    changes(applicant.application(), "SIGNING_PENDING");
    dispatch();

    assertThat(tries(applicant.application(), "PUSH")).containsExactly("REFUSED");
  }

  @Test
  void contactThatCannotBeReadNowIsReadAgain() {
    Applicant applicant = applicant();
    others().failing.put("/data", 500);

    changes(applicant.application(), "COMPLETED");
    dispatch();
    others().reset();
    dispatchToTheEnd(applicant.application());

    assertThat(tries(applicant.application(), "EMAIL")).containsExactly("UNAVAILABLE", "SENT");
  }

  // PRD-001 AC-023
  @Test
  void noMessageCarriesAnIdentityNumberOrAnAccountNumber() {
    Applicant applicant = applicant();
    pushTarget(applicant, "device-seven");
    changes(applicant.application(), "REJECTED");
    dispatchToTheEnd(applicant.application());

    assertThat(others().requests)
        .filteredOn(call -> call.body().contains(applicant.application().toString()))
        .hasSize(3)
        .allSatisfy(call ->
            // A random ID can end in 12 digits, so the IDs are taken out first.
            assertThat(UUID_TEXT.matcher(call.body()).replaceAll(""))
                .doesNotContainPattern("[0-9]{12}")
                .doesNotContainIgnoringCase("reason"));
  }
}
