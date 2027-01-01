package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.s3.S3Client;

/** What is taken as a file of an application, and how it is kept (PRD-001 FR-020). */
class FileIT extends Stack {
  @Autowired S3Client store;

  @AfterEach
  void repair() {
    others().reset();
  }

  private byte[] object(UUID file) {
    String key = objectOf(file);
    return store
        .getObjectAsBytes(request -> request.bucket(Containers.BUCKET).key(key))
        .asByteArray();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void fileIsKeptEncryptedAndDescribedByItsContract() throws NoSuchAlgorithmException {
    UUID application = applicant();
    byte[] image = jpeg();
    UUID file = UUID.randomUUID();

    var answer = upload(application, file, "ID_FRONT", image);

    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    assertThat(Contracts.problems("openapi.yaml", "File", answer.json())).isEmpty();
    assertThat(answer.json().get("contentType").asString()).isEqualTo("image/jpeg");
    byte[] kept = object(file);
    assertThat(objectOf(file)).startsWith("applications/" + application + "/files/");
    assertThat(
            owner()
                .sql("select object_digest from stored_file where file_id = :file")
                .param("file", file)
                .query(String.class)
                .single())
        .isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(kept)));
    assertThat(kept).hasSize(image.length + 12 + 16);
    assertThat(new String(kept, StandardCharsets.ISO_8859_1))
        .doesNotContain(new String(image, 3, image.length - 3, StandardCharsets.ISO_8859_1));
    assertThat(
            owner()
                .sql("select wrapped_key from application_key where application_id = :id")
                .param("id", application)
                .query(String.class)
                .single())
        .startsWith("vault:v1:");
    assertThat(audited(application)).containsExactly("file-uploaded");
    var list = api().get("/v1/applications/" + application + "/files", ekyc());
    assertThat(Contracts.problems("openapi.yaml", "FileList", list.json())).isEmpty();
    assertThat(list.json().get("items").get(0).get("fileId").asString()).isEqualTo(file.toString());
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  @Tag("API-004")
  void repeatedUploadIsOneFileAndOtherContentUnderItsIdIsRefused() {
    UUID application = applicant();
    byte[] image = jpeg();
    UUID file = stored(application, "SELFIE", image);

    var again = upload(application, file, "SELFIE", image);
    var other = upload(application, file, "SELFIE", jpeg());
    var elsewhere = upload(applicant(), file, "SELFIE", image);

    assertThat(again.status()).isEqualTo(200);
    assertThat(other.status()).isEqualTo(409);
    assertThat(other.json().get("reason").asString()).isEqualTo("OTHER_CONTENT");
    assertThat(elsewhere.status()).isEqualTo(409);
    assertThat(rows("stored_file", application)).isEqualTo(1);
    assertThat(audited(application)).containsExactly("file-uploaded");
  }

  @Test
  void eachKindNeedsItsConsent() {
    UUID application = applicant();
    others().consents.put(application.toString(), List.of("IDENTITY_DOCUMENT"));

    var selfie = upload(application, UUID.randomUUID(), "SELFIE", jpeg());
    var card = upload(application, UUID.randomUUID(), "ID_BACK", jpeg());
    var unknown = upload(UUID.randomUUID(), UUID.randomUUID(), "ID_BACK", jpeg());

    assertThat(selfie.status()).isEqualTo(403);
    assertThat(selfie.json().get("reason").asString()).isEqualTo("NO_CONSENT");
    assertThat(card.status()).isEqualTo(200);
    assertThat(unknown.status()).isEqualTo(403);
    assertThat(rows("stored_file", application)).isEqualTo(1);
  }

  @Test
  @Tag("INPUT-02")
  void contentThatIsNotItsKindIsRefused() {
    UUID application = applicant();
    UUID file = UUID.randomUUID();
    String token = customer(application);

    var text =
        api()
            .upload(
                path(application, file, "SELFIE"),
                token,
                "image/jpeg",
                "not an image".getBytes(StandardCharsets.UTF_8));
    var imageAsChip = api().upload(path(application, file, "CHIP"), token, "image/png", jpeg());
    var written =
        api().upload(path(application, file, "SIGNED_TERMS"), token, "image/jpeg", jpeg());
    var chip =
        api()
            .upload(
                path(application, UUID.randomUUID(), "CHIP"),
                token,
                "application/json",
                "{\"documentNumber\":\"001099000001\"}".getBytes(StandardCharsets.UTF_8));

    assertThat(List.of(text.status(), imageAsChip.status(), written.status())).containsOnly(415);
    assertThat(chip.status()).as(chip.body()).isEqualTo(200);
  }

  @Test
  @Tag("TX-008")
  void endedApplicationTakesNoFile() {
    UUID application = applicant();
    stored(application, "ID_FRONT", jpeg());
    publish(STATUS, statusChanged(application, "CANCELLED", nextSequence()));

    var answer = upload(application, UUID.randomUUID(), "ID_BACK", jpeg());

    assertThat(answer.status()).isEqualTo(409);
    assertThat(answer.json().get("reason").asString()).isEqualTo("CLOSED");
    assertThat(rows("stored_file", application)).isEqualTo(1);
    assertThat(audited(application)).containsExactly("file-uploaded");
  }

  @Test
  void applicationHoldsAtMostThirtyFiles() {
    UUID application = applicant();
    for (int file = 0; file < 30; file++) {
      stored(application, "ID_FRONT", jpeg());
    }

    var answer = upload(application, UUID.randomUUID(), "ID_FRONT", jpeg());

    assertThat(answer.status()).isEqualTo(409);
    assertThat(answer.json().get("reason").asString()).isEqualTo("TOO_MANY");
  }

  @Test
  @Tag("CON-002")
  void uploadsAtTheSameTimeShareOneDataKey() {
    UUID application = applicant();
    byte[] one = jpeg();
    byte[] two = jpeg();
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();

    CompletableFuture.allOf(
            CompletableFuture.runAsync(() -> upload(application, first, "ID_FRONT", one)),
            CompletableFuture.runAsync(() -> upload(application, second, "ID_BACK", two)))
        .join();

    for (var expected : List.of(first, second)) {
      var download = api().download(content(grant(ekyc(), application, expected, "ekyc")), ekyc());
      assertThat(download.statusCode()).isEqualTo(200);
      assertThat(download.body()).isEqualTo(expected.equals(first) ? one : two);
    }
  }

  @Test
  void failedStoreLeavesNoFileAndTheRepeatStoresIt() {
    UUID application = applicant();
    byte[] image = jpeg();
    UUID file = UUID.randomUUID();
    owner().sql("revoke insert on outbox_event from document_app").update();
    try {
      assertThat(upload(application, file, "SELFIE", image).status()).isEqualTo(503);
      var list = api().get("/v1/applications/" + application + "/files", ekyc());
      assertThat(list.json().get("items").size()).isZero();
    } finally {
      owner().sql("grant insert on outbox_event to document_app").update();
    }

    assertThat(upload(application, file, "SELFIE", image).status()).isEqualTo(200);
    var download = api().download(content(grant(ekyc(), application, file, "ekyc")), ekyc());
    assertThat(download.body()).isEqualTo(image);
  }
}
