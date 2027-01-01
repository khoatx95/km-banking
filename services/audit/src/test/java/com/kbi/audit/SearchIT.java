package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class SearchIT extends Stack {
  @Autowired MeterRegistry metrics;

  @Test
  @Tag("DB-010")
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-004")
  @Tag("DB-002")
  @Tag("AUDIT-04")
  @Tag("AUDIT-05")
  void searchAnswersByTheContractAndIsItselfRecorded() {
    UUID application = UUID.randomUUID();
    recorded(application, "check-completed");

    var answer = api().get("/v1/audit-entries?applicationId=" + application, auditor());

    assertThat(answer.status()).isEqualTo(200);
    assertThat(Contracts.problems("openapi.yaml", "EntryPage", answer.json())).isEmpty();
    JsonNode found = answer.json().get("items").get(0);
    assertThat(found.get("action").asString()).isEqualTo("check-completed");
    assertThat(found.get("source").asString()).isEqualTo("screening");
    assertThat(found.get("ruleVersion").asString()).isEqualTo("rules-1");
    assertThat(actions(application)).containsExactly("check-completed", "audit-searched");
    var search =
        runtime()
            .sql(
                "select actor || ' ' || coalesce(reference, '-') from audit_entry where"
                    + " application_id = :id and action_code = 'audit-searched'")
            .param("id", application)
            .query(String.class)
            .single();
    assertThat(search).isEqualTo("auditor-1 -");
  }

  @Test
  @Tag("API-008")
  @Tag("API-009")
  @Tag("DB-009")
  void pagesAndFiltersSelectTheRightEntries() {
    UUID application = UUID.randomUUID();
    final Instant before = Instant.now();
    recorded(application, "first-step");
    recorded(application, "second-step");
    recorded(application, "third-step");

    String all = "/v1/audit-entries?actor=screening&applicationId=" + application;
    var first = api().get(all + "&limit=2", auditor()).json();
    var second =
        api().get(all + "&limit=2&cursor=" + first.get("nextCursor").asString(), auditor()).json();

    List<String> actions = new ArrayList<>();
    first.get("items").forEach(item -> actions.add(item.get("action").asString()));
    second.get("items").forEach(item -> actions.add(item.get("action").asString()));
    assertThat(actions).containsExactly("third-step", "second-step", "first-step");
    assertThat(second.hasNonNull("nextCursor")).isFalse();
    assertThat(count(all + "&action=second-step")).isEqualTo(1);
    assertThat(count(all + "&from=" + before)).isEqualTo(3);
    assertThat(count(all + "&to=" + before)).isZero();
  }

  @Test
  @Tag("API-002")
  @Tag("ERR-002")
  @Tag("INPUT-03")
  void malformedRequestsDoNotBecomeServerErrors() {
    var multipart =
        api().send("GET", "/v1/audit-entries?limit=1", auditor(), null, "multipart/form-data");
    var withBody =
        api().send("GET", "/v1/audit-entries?limit=1", auditor(), "x", "multipart/form-data");
    var unnamed =
        api().get("/v1/audit-entries?=null&%E2%AF%8A%C3%B5=&%E2%AF%8A%C3%B5=null", auditor());

    var strangeNames =
        api()
            .get(
                "/v1/audit-entries?%C3%88=null&z=null&%F3%8B%A4%A3=0"
                    + "&%C2%BF%C2%83%14%C3%B0%C2%97m=null",
                auditor());

    assertThat(strangeNames.status()).isLessThan(500);
    assertThat(multipart.status()).isLessThan(500);
    assertThat(withBody.status()).isLessThan(500);
    assertThat(unnamed.status()).isLessThan(500);
  }

  @Test
  @Tag("API-002")
  @Tag("ERR-002")
  @Tag("CONTRACT-007")
  @Tag("INPUT-03")
  @Tag("INPUT-04")
  @Tag("ABUSE-03")
  void invalidParametersAreProblemByTheContract() {
    for (String query :
        List.of(
            "limit=0",
            "limit=101",
            "limit=100000",
            "cursor=abc",
            "applicationId=not-a-uuid",
            "from=yesterday",
            "action=NOT+A+CODE")) {
      var answer = api().get("/v1/audit-entries?" + query, auditor());
      assertThat(answer.status()).as(query).isEqualTo(400);
      assertThat(answer.header("Content-Type")).as(query).startsWith("application/problem+json");
      assertThat(Contracts.problems("openapi.yaml", "Problem", answer.json())).isEmpty();
      assertThat(answer.body()).doesNotContain("Exception").doesNotContain("com.kbi");
    }
  }

  @Test
  @Tag("INPUT-06")
  void sqlInParameterIsRefusedAndChangesNothing() {
    UUID application = UUID.randomUUID();
    recorded(application, "check-completed");

    for (String attack : List.of("x%27+or+%271%27%3D%271", "%27%3B+drop+table+audit_entry%3B--")) {
      assertThat(api().get("/v1/audit-entries?actor=" + attack, auditor()).status()).isEqualTo(400);
      assertThat(api().get("/v1/audit-entries?action=" + attack, auditor()).status())
          .isEqualTo(400);
    }
    assertThat(entries(application)).isPositive();
  }

  @Test
  @Tag("OBS-001")
  @Tag("OBS-002")
  @Tag("OBS-003")
  void requestsErrorsAndEntriesAreMeasured() {
    api().get("/v1/audit-entries?limit=1", auditor());
    api().get("/v1/audit-entries?limit=0", auditor());
    recorded(UUID.randomUUID(), "check-completed");

    assertThat(metrics.find("http.server.requests").tag("status", "200").timers()).isNotEmpty();
    assertThat(metrics.find("http.server.requests").tag("status", "400").timers()).isNotEmpty();
    assertThat(
            metrics.find("kbi.audit.entries.recorded").tag("source", "screening").counter().count())
        .isPositive();
    assertThat(metrics.find("kbi.audit.entries.delay").timers()).isNotEmpty();
  }

  private int count(String path) {
    return api().get(path, auditor()).json().get("items").size();
  }
}
