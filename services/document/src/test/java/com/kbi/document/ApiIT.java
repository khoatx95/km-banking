package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as the applicant, ekyc and review use it. */
class ApiIT extends Stack {
  private static final String GRANTS = "/v1/read-grants";

  private static void conforms(String schema, Api.Answer answer) {
    assertThat(Contracts.problems("openapi.yaml", schema, answer.json()))
        .as(answer.body())
        .isEmpty();
  }

  private Api.Answer grantWith(String body) {
    return api().post(GRANTS, ekyc(), body);
  }

  @Test
  @Tag("API-002")
  @Tag("API-010")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-007")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-05")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    UUID id = UUID.randomUUID();
    String valid =
        "{\"applicationId\":\"%s\",\"fileId\":\"%s\",\"reader\":\"%s\",\"purpose\":\"%s\"%s}";
    var refused =
        List.of(
            grantWith("{}"),
            grantWith(String.format(valid, id, id, "onboarding", "test", "")),
            grantWith(String.format(valid, id, id, "ekyc", "Not Allowed", "")),
            grantWith(String.format(valid, id, id, "ekyc", "test", ",\"extra\":1")),
            grantWith(String.format(valid, "not-a-uuid", id, "ekyc", "test", "")),
            api().get("/v1/applications/not-a-uuid/files", ekyc()),
            api()
                .upload(
                    "/v1/applications/" + id + "/files/" + id + "?kind=PASSPORT",
                    customer(id),
                    "image/jpeg",
                    jpeg()));

    for (Api.Answer answer : refused) {
      assertThat(answer.status()).as(answer.body()).isEqualTo(400);
      assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
      conforms("Problem", answer);
      assertThat(answer.body()).doesNotContain("Exception").doesNotContain("com.kbi");
    }
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  void theAnswersOfTheGrantsAndTheFilesFollowTheContract() {
    UUID application = applicant();
    UUID file = stored(application, "PORTRAIT", jpeg());

    var listed = api().get("/v1/applications/" + application + "/files", ekyc());
    var granted = askGrant(ekyc(), application, file, "ekyc");

    conforms("FileList", listed);
    conforms("Grant", granted);
    assertThat(granted.status()).isEqualTo(201);
  }

  @Test
  @Tag("API-008")
  @Tag("API-009")
  @Tag("ABUSE-03")
  void theListOfFilesIsGivenInPages() {
    UUID application = applicant();
    final UUID first = stored(application, "ID_FRONT", jpeg());
    final UUID second = stored(application, "ID_BACK", jpeg());
    final UUID third = stored(application, "SELFIE", jpeg());
    String files = "/v1/applications/" + application + "/files";

    var page = api().get(files + "?limit=2", ekyc());
    var rest = api().get(files + "?limit=2&cursor=" + second, ekyc());

    assertThat(api().get(files + "?limit=101", ekyc()).status()).isEqualTo(400);
    conforms("FileList", page);
    conforms("FileList", rest);
    assertThat(page.json().get("items").valueStream().map(item -> item.get("fileId").asString()))
        .containsExactly(third.toString(), second.toString());
    assertThat(page.json().get("nextCursor").asString()).isEqualTo(second.toString());
    assertThat(rest.json().get("items").valueStream().map(item -> item.get("fileId").asString()))
        .containsExactly(first.toString());
    assertThat(rest.json().get("nextCursor").isNull()).isTrue();
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void whatDoesNotExistIsNotFound() {
    var missing = askGrant(ekyc(), UUID.randomUUID(), UUID.randomUUID(), "ekyc");
    var content = api().get(content("a".repeat(43)), ekyc());

    assertThat(missing.status()).isEqualTo(404);
    assertThat(missing.json().get("reason").asString()).isEqualTo("UNKNOWN");
    assertThat(content.status()).isEqualTo(404);
  }

  @Test
  @Tag("API-006")
  void bodiesOfTheWrongTypeOrSizeAreRefused() {
    UUID id = UUID.randomUUID();
    var wrong = api().send("POST", GRANTS, ekyc(), "reader=ekyc", "text/plain");
    var largeGrant = grantWith("1".repeat(20_000));
    var largeFile = upload(applicant(), id, "SELFIE", new byte[10 * 1024 * 1024 + 1]);

    assertThat(wrong.status()).isIn(400, 415);
    assertThat(largeGrant.status()).isEqualTo(413);
    assertThat(largeFile.status()).isEqualTo(413);
  }

  @Test
  @Tag("REGR-03")
  void refusalOfWholeUploadReachesTheCallerThatStillSends() throws IOException {
    UUID application = applicant();
    byte[] file = new byte[10 * 1024 * 1024 + 1];
    String request = path(application, UUID.randomUUID(), "SELFIE");
    String token = "Authorization: Bearer " + customer(application) + "\r\n";

    assertThat(answerTo(request, "", file)).startsWith("HTTP/1.1 401");
    assertThat(answerTo(request, token, file)).startsWith("HTTP/1.1 413");
  }

  /** Sends the whole file and then reads the start of the answer, as an app that uploads does. */
  private String answerTo(String request, String authorization, byte[] file) throws IOException {
    String head =
        "PUT "
            + request
            + " HTTP/1.1\r\nHost: localhost\r\n"
            + authorization
            + "Content-Type: image/jpeg\r\nContent-Length: "
            + file.length
            + "\r\nConnection: close\r\n\r\n";
    try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
      socket.setSoTimeout(10_000);
      socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
      socket.getOutputStream().write(file);
      socket.getOutputStream().flush();
      return new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII);
    }
  }

  @Test
  @Tag("INPUT-06")
  @Tag("INPUT-09")
  @Tag("INPUT-12")
  void injectionTraversalAndMalformedBodiesChangeNothing() {
    UUID id = UUID.randomUUID();
    var sql =
        grantWith(
            "{\"applicationId\":\""
                + id
                + "\",\"fileId\":\""
                + id
                + "\",\"reader\":\"ekyc\",\"purpose\":\"'; drop table stored_file; --\"}");
    var traversal = api().get("/v1/read-grants/..%2F..%2Factuator%2Fenv/content", ekyc());
    var broken = grantWith("{\"applicationId\":");

    assertThat(sql.status()).isEqualTo(400);
    assertThat(traversal.status()).isIn(400, 401, 404);
    assertThat(broken.status()).isEqualTo(400);
    assertThat(owner().sql("select count(*) from stored_file").query(Long.class).single())
        .isNotNull();
  }
}
