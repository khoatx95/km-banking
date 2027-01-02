package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;

/** Every operation through its adapter against the provider simulator, by the contract. */
@ExtendWith(OutputCaptureExtension.class)
class CapabilitiesIT extends Stack {

  private JsonNode succeeded(Example example, UUID application, String schema, String data) {
    String reference = "ref-" + UUID.randomUUID();
    var answer =
        data == null
            ? call(example, application, reference)
            : call(example, application, reference, data);
    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    assertThat(Contracts.problems("openapi.yaml", schema, answer.json())).isEmpty();
    assertThat(answer.json().get("outcome").asString()).isEqualTo("SUCCEEDED");
    assertThat(Simulator.requests(reference)).hasSize(1);
    return answer.json();
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-004")
  @Tag("EXT-005")
  void everyOperationAnswersByItsContract() {
    UUID application = UUID.randomUUID();

    var chip = succeeded(CHIP, application, "VerifyChipResult", null).get("result");
    assertThat(chip.get("authentic").asBoolean()).isTrue();
    assertThat(chip.get("hashAlgorithm").asString()).isEqualTo("SHA-256");
    assertThat(chip.get("dataGroups").get(0).get("number").asInt()).isEqualTo(13);
    assertThat(chip.get("dataGroups").get(0).get("hash").asString()).isEqualTo("0".repeat(64));
    succeeded(IDENTITY, application, "ReadIdentityResult", null);
    var search = succeeded(SEARCH, application, "SearchWatchlistsResult", null).get("result");
    assertThat(search.get("matches")).isEmpty();
    assertThat(search.get("dataAsOf").asString()).isNotBlank();
    assertThat(succeeded(SIM, application, "CheckSimOwnerResult", null).get("result").asString())
        .isEqualTo("MATCH");
    succeeded(SMS, application, "SendSmsResult", null);
    succeeded(PUSH, application, "SendPushResult", null);
    succeeded(EMAIL, application, "SendEmailResult", null);
    succeeded(CUSTOMER, application, "CreateCustomerResult", null);
    succeeded(ACCOUNT, application, "CreateAccountResult", null);
    succeeded(FIND_CUSTOMER, application, "FindCustomerResult", null);
    var held = succeeded(FIND_REFERENCE, application, "FindByReferenceResult", null);
    assertThat(held.get("result").get("accountState").asString()).isEqualTo("ACTIVE");
    succeeded(CLOSURE, application, "CloseRecordsResult", null);
  }

  @Test
  void theImagesAreStreamedToTheVendorAndNeverStored() {
    UUID application = UUID.randomUUID();
    final int before = Settings.DOCUMENTS.served.size();

    var text =
        succeeded(
            EXTRACT,
            application,
            "ExtractTextResult",
            "{\"front\":" + grants("front") + ",\"back\":" + grants("back") + "}");
    succeeded(
        MATCH,
        application,
        "MatchFacesResult",
        "{\"portrait\":" + grants("portrait") + ",\"selfie\":" + grants("selfie") + "}");
    succeeded(ATTACK, application, "DetectAttackResult", "{\"selfie\":" + grants("selfie") + "}");

    assertThat(text.get("result").get("fields").get("fullName").asString()).isNotBlank();
    assertThat(Settings.DOCUMENTS.served).hasSize(before + 5);
    // The token is asked once and reused.
    assertThat(Settings.DOCUMENTS.tokens.get()).isEqualTo(1);
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-004")
  void providerGetsTheAllowedFieldsOnlyWithTheNamesOfTheCall() {
    UUID application = UUID.randomUUID();
    String reference = "sent-" + application;

    var answer = call(SEARCH, application, reference, SEARCH.data());

    var sent = Simulator.requests(reference).getFirst();
    String operation = answer.json().get("operationId").asString();
    assertThat(sent.get("path").asString()).isEqualTo("watchlist/search");
    assertThat(sent.get("headers").get("X-Operation-Id").asString()).isEqualTo(operation);
    assertThat(sent.get("headers").get("X-Application-Id").asString())
        .isEqualTo(application.toString());
    assertThat(sent.get("headers").get("X-Message-Reference").asString()).isEqualTo(reference);
    assertThat(sent.get("operationId").asString()).isEqualTo(operation);
    assertThat(sent.get("fields").valueStream().map(JsonNode::asString))
        .containsExactly("dateOfBirth", "fullName", "nationality");
  }

  @Test
  @Tag("INPUT-09")
  void grantCannotReachAnotherPathOfTheDocumentService() {
    int before = Settings.DOCUMENTS.served.size();

    for (String grant : List.of("..", ".", "../content", "a/b", "a%2Fb")) {
      var answer =
          call(
              ATTACK,
              UUID.randomUUID(),
              "path-" + UUID.randomUUID(),
              "{\"selfie\":{\"grants\":[\"" + grant + "\"]}}");

      assertThat(answer.status()).as(grant + answer.body()).isEqualTo(400);
    }
    assertThat(Settings.DOCUMENTS.served).hasSize(before);
  }

  @Test
  void usedGrantIsRefusedAsAnInvalidRequest() {
    UUID application = UUID.randomUUID();
    String data = "{\"selfie\":" + grants("selfie") + "}";
    succeeded(ATTACK, application, "DetectAttackResult", data);

    var again = call(ATTACK, application, "again-" + application, data);

    assertThat(again.status()).as(again.body()).isEqualTo(422);
    assertThat(again.json().get("outcome").asString()).isEqualTo("INVALID_REQUEST");
  }

  @Test
  void signingIsStartedAndItsEvidenceReadWhenSigned() {
    UUID application = UUID.randomUUID();
    var started = succeeded(SIGNING, application, "StartSigningResult", null);
    String reference = started.get("providerReference").asString();

    var evidence =
        succeeded(
            new Example(
                "/v1/e-signature/evidence-requests", "document", "e-signature/evidence", null),
            application,
            "GetEvidenceResult",
            "{\"signingReference\":\"" + reference + "\"}");

    assertThat(evidence.get("result").get("certificateChain")).isNotEmpty();
  }

  @Test
  void declinedIsNotReportedAsFailure() {
    UUID application = UUID.randomUUID();

    var answer =
        call(
            IDENTITY,
            application,
            "declined-" + application,
            "{\"identityNumber\":\"001090000000\",\"consentReference\":\"c-1\"}");

    assertThat(answer.status()).isEqualTo(200);
    assertThat(answer.json().get("outcome").asString()).isEqualTo("DECLINED");
    assertThat(answer.json().get("reasonCodes").get(0).asString()).isEqualTo("not-found");
    assertThat(answer.json().has("result")).isFalse();
  }

  @Test
  @Tag("DB-001")
  @Tag("CONS-001")
  @Tag("AUDIT-04")
  @Tag("AUDIT-05")
  void theOperationAndItsAuditEntryHoldIdentifiersOnly(CapturedOutput output) {
    UUID application = UUID.randomUUID();
    String reference = "audit-" + application;

    final var answer = call(SIM, application, reference);
    call(EMAIL, application, reference);
    call(CUSTOMER, application, reference);

    assertThat(audited(application))
        .containsExactly(
            "provider-check-sim-owner SUCCEEDED",
            "provider-send-email SUCCEEDED",
            "provider-create-customer SUCCEEDED");
    for (String event : outbox(application)) {
      JsonNode json = Events.JSON.readTree(event);
      assertThat(Contracts.problems("asyncapi.yaml", "AuditRecorded", json)).isEmpty();
      assertThat(json.get("data").get("reference").asString()).isNotEmpty();
    }
    var row =
        owner()
            .sql(
                "select provider_name, caller, caller_reference, outcome, attempts,"
                    + " provider_reference from provider_operation where operation_id ="
                    + " cast(:id as uuid)")
            .param("id", answer.json().get("operationId").asString())
            .query()
            .singleRow();
    assertThat(row)
        .containsEntry("provider_name", "simulator")
        .containsEntry("caller", "identity")
        .containsEntry("caller_reference", reference)
        .containsEntry("outcome", "SUCCEEDED")
        .containsEntry("attempts", 1);
    String stored =
        owner()
            .sql(
                "select coalesce(string_agg(o::text, ' '), '') from provider_operation o where"
                    + " application_id = :id")
            .param("id", application)
            .query(String.class)
            .single();
    for (String personal :
        List.of("Nguyen", "84900000001", "001090000001", "example.invalid", "Example Street")) {
      assertThat(stored).doesNotContain(personal);
      assertThat(String.join(" ", outbox(application))).doesNotContain(personal);
      assertThat(output.getOut()).doesNotContain(personal);
    }
  }

  @Test
  @Tag("CFG-006")
  @Tag("CFG-007")
  void adapterWhoseFlagIsOffAnswersUnavailableWithoutCallingItsProvider() {
    var settings = Instances.settings("integration_flags");
    settings.put("integration.features.telco-enabled", "false");
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      UUID application = UUID.randomUUID();

      var off =
          api.post(SIM.path(), token("identity"), SIM.body(application, "off-" + application));
      var on =
          api.post(
              SEARCH.path(), token("screening"), SEARCH.body(application, "on-" + application));

      assertThat(off.status()).isEqualTo(503);
      assertThat(off.header("Retry-After")).isNotEmpty();
      assertThat(off.json().get("reasonCodes").get(0).asString()).isEqualTo("feature-off");
      assertThat(Contracts.problems("openapi.yaml", "OutcomeProblem", off.json())).isEmpty();
      assertThat(Simulator.requests("off-" + application)).isEmpty();
      assertThat(on.status()).isEqualTo(200);
      assertThat(
              owner("integration_flags")
                  .sql("select count(*) from provider_operation")
                  .query(Long.class)
                  .single())
          .isEqualTo(1);
    }
  }

  @Test
  @Tag("CONTRACT-007")
  @Tag("API-002")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-12")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    UUID application = UUID.randomUUID();
    String screening = token("screening");
    var broken =
        List.of(
            Map.entry(SEARCH.path(), "{}"),
            Map.entry(SEARCH.path(), "not json"),
            Map.entry(SEARCH.path(), Example.body(application, "bad reference!", SEARCH.data())),
            Map.entry(SEARCH.path(), Example.body(application, "r", null)),
            Map.entry(SEARCH.path(), Example.body(application, "r", "{\"fullName\":\"A\"}")),
            Map.entry(
                SEARCH.path(),
                Example.body(
                    application, "r", "{\"fullName\":\"A\\u0000\",\"nationality\":\"VN\"}")),
            Map.entry(
                SEARCH.path(),
                Example.body(application, "r", "{\"fullName\":\"A\",\"nationality\":\"V\"}")),
            Map.entry(
                SEARCH.path(),
                Example.body(
                    application, "r", "{\"fullName\":\"A\",\"nationality\":\"VN\",\"extra\":1}")));

    for (var request : broken) {
      var answer = api().post(request.getKey(), screening, request.getValue());
      assertThat(answer.status()).as(request.getValue() + answer.body()).isEqualTo(400);
      assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
      assertThat(Contracts.problems("openapi.yaml", "Problem", answer.json())).isEmpty();
    }
  }

  @Test
  @Tag("INPUT-02")
  void oversizedRequestIsRefused() {
    String large = "{\"text\":\"" + "x".repeat(20_000) + "\"}";

    assertThat(api().post(SMS.path(), token("identity"), large).status()).isEqualTo(413);
  }
}
