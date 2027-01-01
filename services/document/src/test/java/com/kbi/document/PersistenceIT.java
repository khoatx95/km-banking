package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.kbi.document.application.model.Delivery;
import com.kbi.document.application.port.in.DeleteObjectsUseCase;
import com.kbi.document.application.port.in.SigningUseCase;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.s3.S3Client;

/** What is stored, and what stays true when two requests run at once. */
class PersistenceIT extends Stack {
  @Autowired SigningUseCase signings;
  @Autowired DeleteObjectsUseCase deletions;
  @Autowired S3Client store;

  @AfterEach
  void repair() {
    others().reset();
  }

  @Test
  @Tag("CON-001")
  @Tag("IDEM-003")
  void uploadsOfOneFileAtTheSameTimeStoreItOnce() {
    for (int round = 0; round < 3; round++) {
      UUID application = applicant();
      UUID file = UUID.randomUUID();
      byte[] image = jpeg();
      others().delayed.put("/consents", 100L);

      var one = CompletableFuture.supplyAsync(() -> upload(application, file, "SELFIE", image));
      var two = CompletableFuture.supplyAsync(() -> upload(application, file, "SELFIE", image));

      // The one that loses the insert is told to try again; neither stores a second file.
      assertThat(one.join().status()).isIn(200, 503);
      assertThat(two.join().status()).isIn(200, 503);
      assertThat(upload(application, file, "SELFIE", image).status()).isEqualTo(200);
      assertThat(rows("stored_file", application)).isEqualTo(1);
      assertThat(audited(application)).filteredOn("file-uploaded"::equals).hasSize(1);
      deletions.deletePending();
      String prefix = "applications/" + application + "/";
      var kept = store.listObjectsV2(request -> request.bucket(Containers.BUCKET).prefix(prefix));
      assertThat(kept.contents())
          .extracting(object -> object.key())
          .containsExactly(objectOf(file));
    }
  }

  @Test
  @Tag("CON-002")
  void oneCommandHandledTwiceAtOnceLeavesOneSigning() {
    UUID application = applicant();
    UUID command = UUID.randomUUID();
    others().delayed.put("e-signature/signings", 300L);
    Runnable ask =
        () ->
            signings.requested(
                new Delivery(UUID.randomUUID(), application, nextSequence()),
                command,
                TERMS,
                TERMS_DIGEST);

    var one = CompletableFuture.runAsync(ask);
    var two = CompletableFuture.runAsync(ask);
    // The one that loses the insert fails and is delivered again.
    var unused = catchThrowable(() -> CompletableFuture.allOf(one, two).join());

    assertThat(rows("signing", application)).isEqualTo(1);
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  @Tag("AUDIT-04")
  void theStoredRecordsBelongTogetherAndSayWhen() {
    UUID application = applicant();
    UUID file = stored(application, "SELFIE", jpeg());
    grant(ekyc(), application, file, "ekyc");

    var stored =
        owner()
            .sql(
                "select f.file_kind || ' ' || f.media_type || ' ' || g.reader || ' ' || g.purpose"
                    + " || ' ' || f.created_by from stored_file f join read_grant g on g.file_id ="
                    + " f.file_id where f.application_id = :id and f.object_key is not null and"
                    + " f.created_at is not null and g.created_at is not null")
            .param("id", application)
            .query(String.class)
            .single();
    assertThat(stored).isEqualTo("SELFIE JPEG ekyc test-read document");
    assertThat(
            owner()
                .sql("select approver from policy_version where policy_version = :version")
                .param("version", TERMS)
                .query(String.class)
                .single())
        .contains("DEC-029");
  }
}
