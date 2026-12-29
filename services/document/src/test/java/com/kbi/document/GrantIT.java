package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** A file is read with a grant that works once, and every read is audited (PRD-001 FR-021). */
class GrantIT extends Stack {
  @Autowired S3Client store;

  @Test
  @Tag("FLOW-001")
  void namedReaderReadsTheFileOnceAndBothStepsAreAudited() {
    UUID application = applicant();
    byte[] image = jpeg();
    UUID file = stored(application, "SELFIE", image);
    var issued = askGrant(ekyc(), application, file, "integration");
    assertThat(Contracts.problems("openapi.yaml", "Grant", issued.json())).isEmpty();
    String grant = issued.json().get("grant").asString();

    var first = api().download(content(grant), integration());
    var second = api().download(content(grant), integration());

    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(first.body()).isEqualTo(image);
    assertThat(first.headers().firstValue("Content-Type")).contains("image/jpeg");
    assertThat(first.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    assertThat(second.statusCode()).isEqualTo(404);
    assertThat(audited(application)).containsExactly("file-uploaded", "read-granted", "file-read");
    assertThat(events(application, "document.audit-recorded.v1").getLast())
        .contains("integration")
        .contains("test-read")
        .doesNotContain(grant);
    assertThat(
            owner()
                .sql("select grant_hash from read_grant where application_id = :id")
                .param("id", application)
                .query(String.class)
                .single())
        .isNotEqualTo(grant);
  }

  @Test
  void anotherReaderOrPastGrantReadsNothingAndTheNamedOneStillCan() {
    UUID application = applicant();
    UUID file = stored(application, "SELFIE", jpeg());
    String grant = grant(ekyc(), application, file, "ekyc");

    assertThat(api().download(content(grant), review()).statusCode()).isEqualTo(404);
    assertThat(api().download(content(grant), ekyc()).statusCode()).isEqualTo(200);

    String late = grant(ekyc(), application, file, "ekyc");
    owner()
        .sql("update read_grant set expires_at = now() - interval '1 second' where used_at is null")
        .update();
    assertThat(api().download(content(late), ekyc()).statusCode()).isEqualTo(404);
  }

  @Test
  void callerNamesOnlyTheReadersItMay() {
    UUID application = applicant();
    UUID file = stored(application, "SELFIE", jpeg());

    assertThat(askGrant(review(), application, file, "review").status()).isEqualTo(201);
    for (var refused :
        List.of(
            askGrant(review(), application, file, "integration"),
            askGrant(ekyc(), application, file, "review"),
            askGrant(ekyc(), applicant(), file, "ekyc"),
            askGrant(ekyc(), application, UUID.randomUUID(), "ekyc"))) {
      assertThat(refused.status()).as(refused.body()).isEqualTo(404);
    }
  }

  @Test
  void changedObjectIsNeverGivenOut() {
    UUID application = applicant();
    UUID file = stored(application, "SELFIE", jpeg());
    String key = objectOf(file);
    var request =
        software.amazon.awssdk.services.s3.model.PutObjectRequest.builder()
            .bucket(Containers.BUCKET)
            .key(key)
            .build();
    store.putObject(request, RequestBody.fromBytes(new byte[64]));

    var answer = api().download(content(grant(ekyc(), application, file, "ekyc")), ekyc());

    assertThat(answer.statusCode()).isEqualTo(500);
    assertThat(new String(answer.body(), java.nio.charset.StandardCharsets.UTF_8))
        .doesNotContain("Exception")
        .doesNotContain("com.kbi");
  }

  @Test
  @Tag("CON-003")
  @Tag("CON-005")
  @Tag("CON-007")
  void oneGrantUsedAtTheSameTimeReadsOnce() {
    UUID application = applicant();
    UUID file = stored(application, "SELFIE", jpeg());
    String grant = grant(ekyc(), application, file, "ekyc");

    var reads =
        IntStream.range(0, 6)
            .mapToObj(number ->
                CompletableFuture.supplyAsync(
                    () -> api().download(content(grant), ekyc()).statusCode()))
            .toList();

    assertThat(reads.stream().map(CompletableFuture::join).toList())
        .containsOnlyOnce(200)
        .containsOnly(200, 404);
  }
}
