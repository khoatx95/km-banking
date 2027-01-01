package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The audit search (PRD-004 FR-020). */
class AuditPagesIT extends Stack {
  static final String APPLICATION = "4f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";

  @BeforeEach
  void oneEntry() {
    AUDIT.responder =
        request ->
            Upstream.Reply.json(
                200,
                "{\"items\":[{\"position\":7,\"eventId\":\""
                    + APPLICATION
                    + "\",\"source\":\"review\",\"occurredAt\":\"2026-01-05T02:00:00Z\","
                    + "\"recordedAt\":\"2026-01-05T02:00:01Z\",\"applicationId\":\""
                    + APPLICATION
                    + "\",\"actor\":\"subject-of-a-reviewer\",\"action\":\"case-taken\","
                    + "\"outcome\":\"OK\",\"reasonCodes\":[\"R-1\",\"R-2\"],"
                    + "\"reference\":null}],\"nextCursor\":\"7\"}");
  }

  @Test
  void openingThePageSearchesNothing() {
    var page = signedIn("auditor").get("/console/audit");

    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.body()).contains("Every search is recorded");
    assertThat(AUDIT.received).isEmpty();
  }

  @Test
  void theAuditorFindsTheEntriesOfAnApplicationPageByPage() {
    var page =
        signedIn("auditor")
            .get(
                "/console/audit?applicationId="
                    + APPLICATION
                    + "&actor=&action=&from=2026-01-05T00%3A00&to=");

    assertThat(page.body())
        .contains("2026-01-05 02:00 UTC", "case-taken", "subject-of-a-reviewer", "R-1, R-2")
        .contains("applicationId=" + APPLICATION, "cursor=7");
    assertThat(AUDIT.last().query())
        .isEqualTo("applicationId=" + APPLICATION + "&from=2026-01-05T00%3A00%3A00Z");
    assertThat(AUDIT.last().headers().get("authorization")).isEqualTo("Bearer token-for-audit");
  }

  @Test
  void theNextPageAsksTheSameFromItsCursor() {
    signedIn("auditor").get("/console/audit?action=case-taken&cursor=7");

    assertThat(AUDIT.last().query()).isEqualTo("action=case-taken&cursor=7");
  }

  @Test
  void valuesThatCannotBeReadAreNotSent() {
    Browser auditor = signedIn("auditor");

    assertThat(auditor.get("/console/audit?applicationId=all").statusCode()).isEqualTo(400);
    assertThat(auditor.get("/console/audit?from=yesterday").statusCode()).isEqualTo(400);
    assertThat(AUDIT.received).isEmpty();
  }

  @Test
  void searchThatIsSwitchedOffShowsTheAreaAsUnavailable() {
    AUDIT.responder = request -> Upstream.Reply.json(404, "{}");

    var page = signedIn("auditor").get("/console/audit?actor=someone");

    assertThat(page.statusCode()).isEqualTo(503);
    assertThat(page.body()).contains("This area is unavailable");
  }

  @Test
  void onlyAnAuditorWhoIsNotAlsoComplianceSearches() {
    for (String[] roles :
        new String[][] {{"reviewer"}, {"compliance"}, {"auditor", "compliance"}}) {
      Browser person = signedIn(roles);

      assertThat(person.get("/console/audit?actor=someone").statusCode()).isEqualTo(403);
      assertThat(person.get("/console").body()).doesNotContain("/console/audit");
    }
    assertThat(AUDIT.received).isEmpty();
  }
}
