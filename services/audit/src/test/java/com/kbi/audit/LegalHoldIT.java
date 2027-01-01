package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

/** Legal holds by two people, over HTTP with real tokens. */
class LegalHoldIT extends Stack {

  @Test
  @Tag("DB-008")
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  @Tag("AUDIT-04")
  @Tag("CONS-001")
  @Tag("CONS-002")
  @Tag("DB-003")
  @Tag("DB-012")
  void onePersonAsksAnotherConfirmsAndTheServicesApply() {
    UUID application = UUID.randomUUID();

    var requested = api().post("/v1/legal-holds", compliance("c-ask"), body(application));

    assertThat(requested.status()).isEqualTo(201);
    assertThat(Contracts.problems("openapi.yaml", "Hold", requested.json())).isEmpty();
    String id = requested.json().get("requestId").asString();
    assertThat(requested.header("Location")).isEqualTo("/v1/legal-holds/" + id);
    assertThat(requested.json().get("status").asString()).isEqualTo("PENDING_CONFIRMATION");
    assertThat(published(application)).isZero();

    var confirmed = confirm(id, "c-confirm");

    assertThat(confirmed.status()).isEqualTo(200);
    assertThat(confirmed.json().get("status").asString()).isEqualTo("PENDING_SERVICES");
    assertThat(Contracts.problems("openapi.yaml", "Hold", confirmed.json())).isEmpty();
    var row =
        runtime()
            .sql(
                "select created_by, updated_by, confirmed_by from legal_hold_request where"
                    + " request_id = :id")
            .param("id", UUID.fromString(id))
            .query()
            .singleRow();
    assertThat(row)
        .containsEntry("created_by", "c-ask")
        .containsEntry("updated_by", "c-confirm")
        .containsEntry("confirmed_by", "c-confirm");
    assertThat(published(application)).isEqualTo(1);
    assertThat(actions(application))
        .containsExactly("legal-hold-requested", "legal-hold-confirmed");

    applied(application, id, "application");
    applied(application, id, "document");
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            assertThat(
                    api().get("/v1/legal-holds/" + id, auditor()).json().get("status").asString())
                .isEqualTo("IN_EFFECT"));
  }

  @Test
  @Tag("ERR-001")
  @Tag("TX-008")
  @Tag("AUDIT-04")
  @Tag("INPUT-05")
  void theSamePersonCannotConfirmAndTheRefusalIsRecorded() {
    UUID application = UUID.randomUUID();
    String withExtras =
        body(application)
            .replace("}", ",\"requestedBy\":\"someone-else\",\"status\":\"IN_EFFECT\"}");
    var requested = api().post("/v1/legal-holds", compliance("c-ask"), withExtras);
    String id = requested.json().get("requestId").asString();
    // Properties the caller may not set are ignored: the person is the token's subject.
    assertThat(requested.json().get("requestedBy").asString()).isEqualTo("c-ask");
    assertThat(requested.json().get("status").asString()).isEqualTo("PENDING_CONFIRMATION");

    var refused = confirm(id, "c-ask");

    assertThat(refused.status()).isEqualTo(403);
    assertThat(Contracts.problems("openapi.yaml", "Problem", refused.json())).isEmpty();
    assertThat(api().get("/v1/legal-holds/" + id, auditor()).json().get("status").asString())
        .isEqualTo("PENDING_CONFIRMATION");
    assertThat(actions(application))
        .containsExactly("legal-hold-requested", "legal-hold-confirmation-refused");
    assertThat(published(application)).isZero();
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  @Tag("API-004")
  @Tag("ERR-001")
  void repeatedRequestIsTheSameRequestAndAnotherOneConflicts() {
    UUID application = UUID.randomUUID();
    var first = api().post("/v1/legal-holds", compliance("c-ask"), body(application));
    var again = api().post("/v1/legal-holds", compliance("c-ask"), body(application));
    var other =
        api()
            .post(
                "/v1/legal-holds",
                compliance("c-ask"),
                body(application).replace("CASE-2026-1", "CASE-2026-2"));

    assertThat(again.json().get("requestId")).isEqualTo(first.json().get("requestId"));
    assertThat(other.status()).isEqualTo(409);
    assertThat(actions(application)).containsExactly("legal-hold-requested");
    String id = first.json().get("requestId").asString();
    assertThat(confirm(id, "c-confirm").status()).isEqualTo(200);
    assertThat(confirm(id, "c-confirm").status()).isEqualTo(200);
    assertThat(confirm(id, "c-third").status()).isEqualTo(409);
    assertThat(published(application)).isEqualTo(1);
  }

  @Test
  @Tag("IDEM-003")
  @Tag("CON-002")
  void concurrentIdenticalRequestsLeaveOneRequest() {
    UUID application = UUID.randomUUID();
    String token = compliance("c-ask");
    var answers = new ArrayList<CompletableFuture<Integer>>();
    for (int attempt = 0; attempt < 8; attempt++) {
      answers.add(
          CompletableFuture.supplyAsync(
              () -> api().post("/v1/legal-holds", token, body(application)).status()));
    }

    List<Integer> statuses = answers.stream().map(CompletableFuture::join).toList();

    assertThat(statuses).contains(201).allMatch(status -> status == 201 || status == 409);
    assertThat(requests(application)).isEqualTo(1);
    assertThat(actions(application)).containsExactly("legal-hold-requested");
  }

  @Test
  @Tag("CONS-002")
  @Tag("CONS-003")
  @Tag("TX-002")
  @Tag("TX-003")
  void withoutItsEventConfirmationDoesNotHappen() {
    UUID application = UUID.randomUUID();
    String id =
        api()
            .post("/v1/legal-holds", compliance("c-ask"), body(application))
            .json()
            .get("requestId")
            .asString();
    owner().sql("revoke insert on outbox_event from audit_app").update();
    try {
      assertThat(confirm(id, "c-confirm").status()).isEqualTo(503);
    } finally {
      owner().sql("grant insert on outbox_event to audit_app").update();
    }

    assertThat(api().get("/v1/legal-holds/" + id, auditor()).json().get("status").asString())
        .isEqualTo("PENDING_CONFIRMATION");
    assertThat(published(application)).isZero();
    assertThat(actions(application)).containsExactly("legal-hold-requested");
  }

  @Test
  @Tag("DB-005")
  @Tag("DB-006")
  @Tag("DB-007")
  void theDatabaseKeepsItsOwnRules() {
    UUID application = UUID.randomUUID();
    String insert =
        "insert into legal_hold_request (request_id, application_id, hold_change, reason_code,"
            + " case_reference, requested_by, requested_at, created_at, updated_at, created_by,"
            + " updated_by) values (gen_random_uuid(), :id, 'PLACE', 'DISPUTE', 'X-1', 'a',"
            + " now(), now(), now(), 'a', 'a')";
    runtime().sql(insert).param("id", application).update();

    assertThatThrownBy(() -> runtime().sql(insert).param("id", application).update())
        .isInstanceOf(DuplicateKeyException.class);
    assertThatThrownBy(() ->
            runtime()
                .sql(
                    "insert into legal_hold_service (request_id, service)"
                        + " values (gen_random_uuid(), 'x')")
                .update())
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() ->
            runtime().sql("insert into outbox_event (id) values (gen_random_uuid())").update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @Tag("API-010")
  @Tag("API-003")
  @Tag("API-006")
  @Tag("INPUT-01")
  @Tag("INPUT-02")
  @Tag("INPUT-03")
  @Tag("INPUT-12")
  @Tag("ERR-002")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-007")
  @Tag("INPUT-09")
  void badRequestsAreRefusedAsProblems() {
    assertThat(api().get("/v1/legal-holds/..%2F..%2Fetc%2Fpasswd", auditor()).status())
        .isEqualTo(400);
    String token = compliance("c-ask");
    String valid = body(UUID.randomUUID());
    var bad =
        Map.of(
            "missing fields", "{}",
            "malformed", "{\"applicationId\":",
            "wrong id", valid.replace("\"applicationId\":\"", "\"applicationId\":\"x"),
            "unknown change", valid.replace("PLACE", "DESTROY"),
            "free text as reference", valid.replace("CASE-2026-1", "Jane Doe, 3 Main St"));
    bad.forEach((name, body) -> {
      var answer = api().post("/v1/legal-holds", token, body);
      assertThat(answer.status()).as(name).isEqualTo(400);
      assertThat(Contracts.problems("openapi.yaml", "Problem", answer.json())).isEmpty();
      assertThat(answer.body()).doesNotContain("Exception").doesNotContain("Jane");
    });
    var large = api().post("/v1/legal-holds", token, "{\"x\":\"" + "a".repeat(20_000) + "\"}");
    assertThat(large.status()).isEqualTo(413);
    assertThat(api().send("POST", "/v1/legal-holds", token, valid, "text/plain").status())
        .isEqualTo(415);
    var unknown = api().get("/v1/legal-holds/" + UUID.randomUUID(), token);
    assertThat(unknown.status()).isEqualTo(404);
    assertThat(confirm(UUID.randomUUID().toString(), "c2").status()).isEqualTo(404);
  }

  @Test
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  @Tag("CONTRACT-007")
  void anUnexpectedFailureTellsNothingAboutTheInside() {
    UUID id = UUID.randomUUID();
    // A value only an administrator could put there makes the mapping fail unexpectedly.
    owner()
        .sql(
            "insert into legal_hold_request (request_id, application_id, hold_change,"
                + " reason_code, case_reference, requested_by, requested_at, created_at,"
                + " updated_at, created_by, updated_by) values (:id, gen_random_uuid(), 'PLACE',"
                + " 'NOT_A_REASON', 'X-1', 'secret-person', now(), now(), now(), 'a', 'a')")
        .param("id", id)
        .update();

    var answer = api().get("/v1/legal-holds/" + id, auditor());
    // The other tests of this database list the requests, which a row like this would fail.
    owner().sql("delete from legal_hold_request where request_id = :id").param("id", id).update();

    assertThat(answer.status()).isEqualTo(500);
    assertThat(Contracts.problems("openapi.yaml", "Problem", answer.json())).isEmpty();
    assertThat(answer.body())
        .doesNotContain("NOT_A_REASON")
        .doesNotContain("secret-person")
        .doesNotContain("Exception")
        .doesNotContain("com.kbi")
        .doesNotContain("\tat ");
  }

  private static String body(UUID application) {
    return "{\"applicationId\":\""
        + application
        + "\",\"change\":\"PLACE\",\"reasonCode\":\"COURT_ORDER\","
        + "\"caseReference\":\"CASE-2026-1\"}";
  }

  private Api.Answer confirm(String id, String person) {
    return api().post("/v1/legal-holds/" + id + "/confirmations", compliance(person), "");
  }

  private long published(UUID application) {
    return runtime()
        .sql("select count(*) from outbox_event where message_key = :key")
        .param("key", application.toString())
        .query(Long.class)
        .single();
  }

  private long requests(UUID application) {
    return runtime()
        .sql("select count(*) from legal_hold_request where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  /** A service tells that it applied the confirmed change. */
  private void applied(UUID application, String requestId, String service) {
    var event =
        Events.envelope(
            service,
            "audit-recorded",
            nextSequence(),
            application,
            Map.of(
                "actor",
                service,
                "action",
                "legal-hold-applied",
                "outcome",
                "COMPLETED",
                "reasonCodes",
                List.of(),
                "reference",
                requestId));
    Events.publish(service + ".audit-recorded.v1", event);
  }
}
