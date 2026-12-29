package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The commands and statuses of onboarding. */
class FlowIT extends Stack {
  private String outcome(UUID application) {
    var answer = api().get(path(application, "phone-owner-check"), Settings.ISSUER.service("risk"));
    assertThat(answer.status()).isEqualTo(200);
    return answer.json().get("outcome").asString();
  }

  @AfterEach
  void repair() {
    others().reset();
  }

  @Test
  @Tag("FLOW-002")
  @Tag("CONTRACT-005")
  void theOwnerOfTheNumberIsAskedAndReported() {
    Applicant applicant = applicant();
    others().owner = "MISMATCH";
    UUID command = UUID.randomUUID();

    publish(PHONE_OWNER, command("phone-owner-requested", applicant.application(), command));

    var published = events(applicant.application(), "identity.phone-owner-checked.v1");
    assertThat(published).hasSize(1);
    var event = Events.JSON.readTree(published.getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "PhoneOwnerChecked", event)).isEmpty();
    assertThat(event.get("data").get("outcome").asString()).isEqualTo("MISMATCH");
    assertThat(outcome(applicant.application())).isEqualTo("MISMATCH");
    var call = others().received("/sim-owner-checks").getLast();
    assertThat(call.body()).contains(applicant.number()).contains("001099000001");
  }

  @Test
  @Tag("FLOW-006")
  @Tag("IDEM-002")
  void theRepeatedCommandPublishesTheStoredResultWithoutAskingAgain() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    publish(PHONE_OWNER, command("phone-owner-requested", applicant.application(), command));
    int asked = others().received("/sim-owner-checks").size();
    others().owner = "MISMATCH";

    publish(PHONE_OWNER, command("phone-owner-requested", applicant.application(), command));

    assertThat(others().received("/sim-owner-checks")).hasSize(asked);
    assertThat(events(applicant.application(), "identity.phone-owner-checked.v1"))
        .hasSize(2)
        .allMatch(event -> event.contains("\"MATCH\""));
  }

  @Test
  @Tag("FLOW-003")
  @Tag("EXT-008")
  void anOperatorThatCannotAnswerGivesUnavailableAndSoDoesMissingData() {
    Applicant silent = applicant();
    others().failing.put("/sim-owner-checks", 503);
    publish(PHONE_OWNER, command("phone-owner-requested", silent.application(), UUID.randomUUID()));
    others().reset();
    Applicant unnamed = applicant();
    others().data = "{\"values\":{}}";
    publish(
        PHONE_OWNER, command("phone-owner-requested", unnamed.application(), UUID.randomUUID()));

    assertThat(outcome(silent.application())).isEqualTo("UNAVAILABLE");
    assertThat(outcome(unnamed.application())).isEqualTo("UNAVAILABLE");
  }

  @Test
  @Tag("FLOW-004")
  @Tag("FLOW-007")
  void commandForServiceThatIsDownWaitsForTheNextSendAndIsNotDeadLettered() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    others().failing.put("/data", 503);
    var first = command("phone-owner-requested", applicant.application(), command);
    Events.publish(PHONE_OWNER, first);
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> !others().received("/" + applicant.application() + "/data").isEmpty());
    others().reset();

    publish(PHONE_OWNER, command("phone-owner-requested", applicant.application(), command));

    assertThat(outcome(applicant.application())).isEqualTo("MATCH");
    assertThat(Topic.values("identity.onboarding-phone-owner-requested.v1.dlt"))
        .noneMatch(value -> value.contains(applicant.application().toString()));
  }

  @Test
  @Tag("FLOW-005")
  void thePasskeyWorksOnlyAfterTheAccountExistsAndCanBeDisabled() {
    Applicant applicant = registered();
    assertThat(credentialState(applicant.application())).isEqualTo("INACTIVE");

    publish(STATUS, statusChanged(applicant.application(), "PROVISIONING", nextSequence()));
    assertThat(credentialState(applicant.application())).isEqualTo("INACTIVE");
    publish(STATUS, statusChanged(applicant.application(), "COMPLETED", nextSequence()));
    assertThat(credentialState(applicant.application())).isEqualTo("ACTIVE");

    UUID command = UUID.randomUUID();
    publish(DISABLE, command("credential-disable-requested", applicant.application(), command));

    assertThat(credentialState(applicant.application())).isEqualTo("DISABLED");
    assertThat(challenge(applicant.application()).status()).isEqualTo(404);
    var event =
        Events.JSON.readTree(
            events(applicant.application(), "identity.credential-disabled.v1").getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "CredentialDisabled", event)).isEmpty();
    assertThat(audited(applicant.application()))
        .containsSubsequence("passkey-registered", "passkey-activated", "credential-disabled");
  }
}
