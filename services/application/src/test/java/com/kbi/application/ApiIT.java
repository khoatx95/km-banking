package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** The REST interface against its contract. */
class ApiIT extends Stack {

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  @Tag("AUDIT-04")
  @Tag("CONS-001")
  void consentAndDataAreRecordedReadAndAuditedByTheContract() {
    UUID application = UUID.randomUUID();

    var consent = consent(application, PROCESSING, "k-1");
    var changed = change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "k-2");
    var current = data(application);

    assertThat(consent.status()).isEqualTo(201);
    assertThat(Contracts.problems("openapi.yaml", "Consent", consent.json())).isEmpty();
    assertThat(changed.status()).isEqualTo(201);
    assertThat(Contracts.problems("openapi.yaml", "DataVersion", changed.json())).isEmpty();
    assertThat(current.status()).isEqualTo(200);
    assertThat(Contracts.problems("openapi.yaml", "DataVersion", current.json())).isEmpty();
    assertThat(current.json().get("values").get("fullName").get("source").asString())
        .isEqualTo("CUSTOMER");
    assertThat(audited(application))
        .containsExactly("consent-recorded", "customer-data-changed", "customer-data-read");
    var row =
        owner()
            .sql(
                "select c.created_by, c.updated_by, v.created_by as writer, v.version_number from"
                    + " consent c join customer_data_version v on v.application_id ="
                    + " c.application_id where c.application_id = :id")
            .param("id", application)
            .query()
            .singleRow();
    assertThat(row)
        .containsEntry("created_by", "onboarding")
        .containsEntry("writer", "onboarding")
        .containsEntry("version_number", 1);
  }

  @Test
  @Tag("AUDIT-05")
  void auditEventsNameWhoAndWhatButNeverTheValues() {
    UUID application = withData();
    data(application);

    for (String event : outbox(application)) {
      var json = Events.JSON.readTree(event);
      assertThat(Contracts.problems("asyncapi.yaml", "AuditRecorded", json)).isEmpty();
      assertThat(json.get("data").get("actor").asString()).isEqualTo("onboarding");
      assertThat(event).doesNotContain("Nguyen").doesNotContain("example.invalid");
    }
  }

  @Test
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-007")
  @Tag("ERR-002")
  @Tag("API-002")
  @Tag("API-010")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    UUID application = consented();
    String consents = path(application, "consents");
    String versions = path(application, "data-versions");
    List<Api.Answer> refused =
        List.of(
            api().keyed(consents, onboarding(), null, consentBody(PROCESSING, "v1")),
            api().keyed(consents, onboarding(), "bad key!", consentBody(PROCESSING, "v1")),
            api().keyed(consents, onboarding(), "k", "{\"textVersion\":\"v1\"}"),
            api().keyed(consents, onboarding(), "k", consentBody("EVERYTHING", "v1")),
            api().keyed(consents, onboarding(), "k", consentBody(PROCESSING, "bad version")),
            api().keyed(versions, onboarding(), "k", "{\"source\":\"CUSTOMER\",\"values\":{}}"),
            api().keyed(versions, onboarding(), "k", "{\"source\":\"CUSTOMER\"}"),
            api().keyed(versions, ekyc(), "k", changeBody("CHIP", "{\"identityNumber\":\"12\"}")),
            api().keyed(versions, ekyc(), "k", changeBody("CHIP", "{\"sex\":\"Q\"}")),
            api()
                .keyed(
                    versions,
                    onboarding(),
                    "k",
                    changeBody("CUSTOMER", "{\"email\":\"not-an-address\"}")),
            api()
                .keyed(
                    versions,
                    onboarding(),
                    "k",
                    changeBody("CUSTOMER", "{\"fullName\":\"a\\u0000b\"}")),
            api().get(path(application, "consents") + "?cursor=not-a-uuid", onboarding()),
            api().get("/v1/applications/not-a-uuid/data", onboarding()));

    for (var answer : refused) {
      assertThat(answer.status()).as(answer.body()).isEqualTo(400);
      assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
      assertThat(Contracts.problems("openapi.yaml", "Problem", answer.json())).isEmpty();
    }
    assertThat(rows("customer_data_version", application)).isZero();
    assertThat(rows("consent", application)).isEqualTo(2);
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-02")
  @Tag("INPUT-12")
  void bodiesOfTheWrongTypeSizeOrShapeAreRefused() throws Exception {
    UUID application = consented();
    String versions = path(application, "data-versions");

    assertThat(api().send("POST", versions, onboarding(), "x", "text/plain").status())
        .isIn(400, 415);
    assertThat(api().keyed(versions, onboarding(), "k", "{\"source\":").status()).isEqualTo(400);
    String large = changeBody("CUSTOMER", "{\"fullName\":\"" + "a".repeat(20_000) + "\"}");
    assertThat(api().keyed(versions, onboarding(), "k", large).status()).isEqualTo(413);
    var chunked =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + versions))
            .header("Authorization", "Bearer " + onboarding())
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", "k")
            .POST(
                HttpRequest.BodyPublishers.fromPublisher(
                    HttpRequest.BodyPublishers.ofString(changeBody("CUSTOMER", CUSTOMER_VALUES))))
            .build();
    assertThat(
            HttpClient.newHttpClient()
                .send(chunked, HttpResponse.BodyHandlers.discarding())
                .statusCode())
        .isEqualTo(413);
    assertThat(rows("customer_data_version", application)).isZero();
  }

  @Test
  @Tag("INPUT-05")
  void propertiesTheCallerDoesNotOwnAreRefused() {
    UUID application = consented();

    var withWhen =
        api()
            .keyed(
                path(application, "consents"),
                onboarding(),
                "k",
                "{\"purpose\":\"BIOMETRIC\",\"textVersion\":\"v1\",\"recordedAt\":"
                    + "\"2000-01-01T00:00:00Z\"}");
    var withSource =
        api()
            .keyed(
                path(application, "data-versions"),
                onboarding(),
                "k2",
                "{\"source\":\"CUSTOMER\",\"version\":99,\"values\":" + CUSTOMER_VALUES + "}");
    var unknownValue =
        change(onboarding(), application, "CUSTOMER", "{\"riskRating\":\"LOW\"}", "k3");

    assertThat(List.of(withWhen.status(), withSource.status(), unknownValue.status()))
        .containsExactly(400, 400, 400);
    assertThat(rows("consent", application)).isEqualTo(2);
  }

  @Test
  @Tag("INPUT-06")
  @Tag("INPUT-09")
  void injectionAndTraversalChangeNothing() {
    UUID application = withData();
    String base = path(application, "consents");

    assertThat(api().get(base + "?cursor=%27%20or%201=1%20--", onboarding()).status())
        .isEqualTo(400);
    assertThat(api().get(base + "?limit=1;drop%20table%20consent", onboarding()).status())
        .isEqualTo(400);
    var stored =
        change(
            onboarding(),
            application,
            "CUSTOMER",
            "{\"currentAddress\":\"x'); drop table consent; --\"}",
            "sql");
    assertThat(stored.status()).isEqualTo(201);
    assertThat(data(application).json().get("values").get("currentAddress").get("value").asString())
        .isEqualTo("x'); drop table consent; --");
    assertThat(api().get("/v1/applications/..%2F..%2Fetc/data", onboarding()).status())
        .isIn(400, 403, 404);
    // Refused by the request firewall, whose error page is itself protected.
    assertThat(api().get("/v1/applications/%2e%2e/data", onboarding()).status())
        .isIn(400, 401, 403, 404);
    assertThat(rows("consent", application)).isEqualTo(2);
  }

  @Test
  @Tag("API-003")
  void anUnknownApplicationHasNoData() {
    var answer = data(UUID.randomUUID());

    assertThat(answer.status()).isEqualTo(404);
    assertThat(Contracts.problems("openapi.yaml", "Problem", answer.json())).isEmpty();
  }

  @Test
  @Tag("ERR-001")
  @Tag("TX-008")
  void refusedBusinessRulesAnswerConflictAndChangeNothing() {
    UUID application = UUID.randomUUID();

    var withoutConsent =
        change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "no-consent");

    assertThat(withoutConsent.status()).isEqualTo(409);
    assertThat(rows("customer_data_version", application)).isZero();
    assertThat(rows("request_key", application)).isZero();
    assertThat(rows("application_record", application)).isZero();

    consent(application, PROCESSING, "c1");
    consent(application, DOCUMENT, "c2");
    change(ekyc(), application, "CHIP", "{\"fullName\":\"NGUYEN VAN A\"}", "chip");
    var overChip =
        change(onboarding(), application, "CUSTOMER", "{\"fullName\":\"Someone\"}", "over");
    var sameAsChip =
        change(onboarding(), application, "CUSTOMER", "{\"fullName\":\"NGUYEN VAN A\"}", "same");

    assertThat(overChip.status()).isEqualTo(409);
    assertThat(sameAsChip.status()).isEqualTo(200);
    assertThat(rows("customer_data_version", application)).isEqualTo(1);
  }

  @Test
  @Tag("API-004")
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  void repeatedRequestHasOneEffectAndReusedKeyConflicts() {
    UUID application = consented();

    var first = change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "same-key");
    var again = change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "same-key");
    var other =
        change(onboarding(), application, "CUSTOMER", "{\"fullName\":\"Other\"}", "same-key");
    var repeatedConsent = consent(application, PROCESSING, "consent-p");
    var otherKey = consent(application, PROCESSING, "another-key");

    assertThat(first.status()).isEqualTo(201);
    assertThat(again.status()).isEqualTo(200);
    assertThat(again.json()).isEqualTo(first.json());
    assertThat(other.status()).isEqualTo(409);
    assertThat(repeatedConsent.status()).isEqualTo(200);
    assertThat(otherKey.status()).isEqualTo(200);
    assertThat(rows("customer_data_version", application)).isEqualTo(1);
    assertThat(rows("consent", application)).isEqualTo(2);
  }

  @Test
  @Tag("IDEM-003")
  @Tag("CON-002")
  void identicalRequestsAtOnceLeaveOneRecord() {
    UUID application = consented();
    var sameKey = new ArrayList<CompletableFuture<Integer>>();
    var newKeys = new ArrayList<CompletableFuture<Integer>>();
    for (int request = 0; request < 8; request++) {
      int number = request;
      sameKey.add(
          CompletableFuture.supplyAsync(() ->
              change(onboarding(), application, "CUSTOMER", CUSTOMER_VALUES, "once").status()));
      newKeys.add(
          CompletableFuture.supplyAsync(
              () -> consent(application, "BIOMETRIC", "biometric-" + number).status()));
    }

    var versions = sameKey.stream().map(CompletableFuture::join).toList();
    var consents = newKeys.stream().map(CompletableFuture::join).toList();

    assertThat(versions).containsOnly(200, 201).filteredOn(status -> status == 201).hasSize(1);
    assertThat(consents).containsOnly(200, 201).filteredOn(status -> status == 201).hasSize(1);
    assertThat(rows("customer_data_version", application)).isEqualTo(1);
    assertThat(rows("consent", application)).isEqualTo(3);
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-003")
  @Tag("CON-007")
  void changesAtOnceKeepEveryValueInUnbrokenVersions() {
    UUID application = consented();
    var values =
        List.of(
            "{\"fullName\":\"A\"}",
            "{\"email\":\"a@example.invalid\"}",
            "{\"occupation\":\"Engineer\"}",
            "{\"currentAddress\":\"1 Street\"}",
            "{\"nationality\":\"VNM\"}",
            "{\"sex\":\"F\"}");
    var running = new ArrayList<CompletableFuture<Integer>>();
    for (int index = 0; index < values.size(); index++) {
      int number = index;
      running.add(
          CompletableFuture.supplyAsync(() ->
              change(onboarding(), application, "CUSTOMER", values.get(number), "w" + number)
                  .status()));
    }

    running.forEach(request -> assertThat(request.join()).isEqualTo(201));

    assertThat(data(application).json().get("values").size()).isEqualTo(6);
    assertThat(data(application).json().get("version").asInt()).isEqualTo(6);
  }

  @Test
  @Tag("API-008")
  @Tag("API-009")
  void pagesFollowEachOtherInTheOrderOfTheRecords() {
    UUID application = consented();
    for (int version = 1; version <= 5; version++) {
      change(
          onboarding(),
          application,
          "CUSTOMER",
          "{\"occupation\":\"job-" + version + "\"}",
          "p" + version);
    }
    List<Integer> versions = new ArrayList<>();
    List<String> consents = new ArrayList<>();
    String cursor = "";
    do {
      JsonNode page =
          api().get(path(application, "data-versions") + "?limit=2" + cursor, onboarding()).json();
      assertThat(Contracts.problems("openapi.yaml", "DataVersionPage", page)).isEmpty();
      page.get("items").forEach(item -> versions.add(item.get("version").asInt()));
      cursor = page.has("nextCursor") ? "&cursor=" + page.get("nextCursor").asString() : "";
    } while (!cursor.isEmpty());
    do {
      JsonNode page =
          api().get(path(application, "consents") + "?limit=1" + cursor, onboarding()).json();
      assertThat(Contracts.problems("openapi.yaml", "ConsentPage", page)).isEmpty();
      page.get("items").forEach(item -> consents.add(item.get("purpose").asString()));
      cursor = page.has("nextCursor") ? "&cursor=" + page.get("nextCursor").asString() : "";
    } while (!cursor.isEmpty());

    assertThat(versions).containsExactly(1, 2, 3, 4, 5);
    assertThat(consents).containsExactly(PROCESSING, DOCUMENT);
  }

  @Test
  @Tag("ABUSE-03")
  @Tag("INPUT-04")
  void thePageSizeIsBounded() {
    String base = path(consented(), "consents");

    assertThat(api().get(base + "?limit=101", onboarding()).status()).isEqualTo(400);
    assertThat(api().get(base + "?limit=0", onboarding()).status()).isEqualTo(400);
    assertThat(api().get(base + "?limit=100", onboarding()).status()).isEqualTo(200);
  }
}
