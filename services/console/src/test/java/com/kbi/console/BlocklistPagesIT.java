package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.MultipartConfigElement;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** The proposal and approval of a blocklist (PRD-004 FR-023 to FR-025). */
@ExtendWith(OutputCaptureExtension.class)
class BlocklistPagesIT extends Stack {
  static final String OF_ANOTHER = "7a0e3a52-6c77-4b57-9d8b-51a5d0b1f002";
  static final String OWN = "8b0e3a52-6c77-4b57-9d8b-51a5d0b1f003";
  static final String FIRST = "079000000001";
  static final String SECOND = "079000000002";

  @Autowired MultipartConfigElement uploads;

  private static String waiting(String id, String by) {
    return "{\"importId\":\""
        + id
        + "\",\"proposedBy\":\""
        + by
        + "\",\"proposedAt\":\"2026-01-05T02:00:00Z\",\"entries\":50000,\"additions\":12,"
        + "\"removals\":3}";
  }

  @BeforeEach
  void twoProposals() {
    SCREENING.responder =
        request ->
            Upstream.Reply.json(
                200,
                request.method().equals("GET")
                    ? "{\"items\":["
                        + waiting(OF_ANOTHER, "subject-of-someone")
                        + ","
                        + waiting(OWN, "subject-of-compliance")
                        + "]}"
                    : "{}");
  }

  private static String approval(String id) {
    return "/console/blocklist/" + id + "/approval";
  }

  private static String importIdOf(String page) {
    return page.split("name=\"importId\" value=\"", 2)[1].substring(0, 36);
  }

  @Test
  void theNumbersOfTheFileArePassedOnAndShownNowhere(CapturedOutput output) {
    Browser compliance = signedIn("compliance");
    String importId = importIdOf(compliance.get("/console/blocklist").body());

    var answer =
        compliance.upload(
            "/console/blocklist",
            "/console/blocklist",
            Map.of("importId", importId),
            "list.txt",
            "\uFEFF" + FIRST + "\r\n\r\n" + SECOND + "\r\n");

    assertThat(answer.statusCode()).isEqualTo(303);
    var sent = SCREENING.to("/v1/blocklist-imports/" + importId);
    assertThat(sent)
        .singleElement()
        .satisfies(request -> assertThat(request.method()).isEqualTo("PUT"));
    assertThat(sent.get(0).headers().get("authorization")).isEqualTo("Bearer token-for-screening");
    // The stub reads bytes as characters; the numbers are digits only.
    assertThat(sent.get(0).body())
        .isEqualTo("{\"identityNumbers\":[\"" + FIRST + "\",\"" + SECOND + "\"]}");
    assertThat(compliance.get("/console/blocklist").body()).doesNotContain(FIRST, SECOND);
    assertThat(output.getAll()).doesNotContain(FIRST, SECOND);
  }

  @Test
  void theListShowsCountsAndOffersTheApprovalOfAnotherPersonsProposalOnly() {
    var page = signedIn("compliance").get("/console/blocklist");

    assertThat(page.body())
        .contains("50000", ">12<", ">3<", "waits for a second person", approval(OF_ANOTHER))
        .doesNotContain(approval(OWN));
    assertThat(SCREENING.last().query()).isEqualTo("status=PENDING");
  }

  @Test
  void anApprovalSendsTheCopy() {
    var answer =
        signedIn("compliance")
            .upload("/console/blocklist", approval(OF_ANOTHER), Map.of(), "copy.txt", FIRST);

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(SCREENING.to("/v1/blocklist-imports/" + OF_ANOTHER + "/approval"))
        .singleElement()
        .satisfies(request -> assertThat(request.body()).contains(FIRST));
  }

  @Test
  void refusedCopyOrOwnProposalIsNotDoneAndNamesNoNumber() {
    Browser compliance = signedIn("compliance");
    for (var refusal :
        Map.of(409, "the copy differs", 403, "A second person has to do this").entrySet()) {
      SCREENING.responder =
          request ->
              request.method().equals("GET")
                  ? Upstream.Reply.json(200, "{\"items\":[]}")
                  : Upstream.Reply.json(refusal.getKey(), "{\"detail\":\"" + FIRST + "\"}");

      var answer =
          compliance.upload(
              "/console/blocklist", approval(OF_ANOTHER), Map.of(), "copy.txt", FIRST);

      assertThat(answer.statusCode()).isEqualTo(refusal.getKey());
      assertThat(answer.body()).contains(refusal.getValue()).doesNotContain(FIRST);
    }
  }

  @Test
  void fileThatCannotBeReadSendsNothingAndNamesTheLineOnly(CapturedOutput output) {
    var answer =
        signedIn("compliance")
            .upload(
                "/console/blocklist",
                approval(OF_ANOTHER),
                Map.of(),
                "copy.txt",
                FIRST + "\n07900000000X\n");

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(answer.body()).contains("Line 2 of the file").doesNotContain(FIRST, "07900000000X");
    assertThat(output.getAll()).doesNotContain(FIRST, "07900000000X");
    assertThat(SCREENING.received).filteredOn(r -> r.method().equals("POST")).isEmpty();
  }

  @Test
  void listOrFileThatIsTooLargeSendsNothing() {
    Browser compliance = signedIn("compliance");
    String tooMany =
        IntStream.rangeClosed(0, 50_000)
            .mapToObj(number -> String.format("%012d", number))
            .collect(Collectors.joining("\n"));
    String tooLarge = "\n".repeat(1024 * 1024 + 1);

    for (String content : new String[] {tooMany, tooLarge}) {
      var answer =
          compliance.upload(
              "/console/blocklist", approval(OF_ANOTHER), Map.of(), "copy.txt", content);

      assertThat(answer.statusCode()).isEqualTo(400);
      assertThat(answer.body()).contains("more than 50,000 numbers");
    }
    assertThat(
            compliance
                .upload(
                    "/console/blocklist",
                    approval(OF_ANOTHER),
                    Map.of(),
                    "copy.txt",
                    "\n".repeat(1100 * 1024))
                .statusCode())
        .isEqualTo(413);
    assertThat(SCREENING.received).filteredOn(r -> r.method().equals("POST")).isEmpty();
  }

  @Test
  void theFullListOf50000NumbersGoesThrough() {
    String full =
        IntStream.range(0, 50_000)
            .mapToObj(number -> String.format("%012d", number))
            .collect(Collectors.joining("\r\n"));

    var answer =
        signedIn("compliance")
            .upload("/console/blocklist", approval(OF_ANOTHER), Map.of(), "copy.txt", full);

    assertThat(answer.statusCode()).isEqualTo(303);
  }

  @Test
  void formWithoutFileIsRefused() {
    var answer =
        signedIn("compliance").upload("/console/blocklist", approval(OF_ANOTHER), Map.of(), "", "");

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(SCREENING.received).filteredOn(r -> r.method().equals("POST")).isEmpty();
  }

  @Test
  void anUploadWithoutTheFormTokenIsRefused() {
    Browser compliance = signedIn("compliance");

    var answer =
        send(
            request(approval(OF_ANOTHER))
                .header("Cookie", compliance.cookie())
                .header("Content-Type", "multipart/form-data; boundary=form-boundary-of-the-tests")
                .POST(
                    java.net.http.HttpRequest.BodyPublishers.ofString(
                        multipart("forged", Map.of(), "copy.txt", FIRST))));

    assertThat(answer.statusCode()).isEqualTo(403);
    assertThat(SCREENING.received).isEmpty();
  }

  @Test
  void noUploadIsWrittenToTheDisk() {
    assertThat((long) uploads.getFileSizeThreshold())
        .isGreaterThanOrEqualTo(uploads.getMaxRequestSize());
  }

  @Test
  void onlyComplianceReachesTheBlocklist() {
    for (String[] roles : new String[][] {{"reviewer"}, {"auditor"}, {"auditor", "compliance"}}) {
      assertThat(signedIn(roles).get("/console/blocklist").statusCode()).isEqualTo(403);
    }
    assertThat(SCREENING.received).isEmpty();
  }
}
