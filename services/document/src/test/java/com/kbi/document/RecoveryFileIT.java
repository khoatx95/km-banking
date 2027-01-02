package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.document.application.port.in.DeleteObjectsUseCase;
import com.kbi.document.application.port.in.EraseExpiredUseCase;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The captures of a recovery and how long they are kept (PRD-005 FR-010 and FR-029). */
class RecoveryFileIT extends Stack {
  private static final String RECOVERY = "identity.recovery-status-changed.v1";

  @Autowired EraseExpiredUseCase erasure;
  @Autowired DeleteObjectsUseCase deletions;

  @AfterEach
  void repair() {
    others().reset();
  }

  /** An application whose files are stored and that has ended, as every recovery finds it. */
  private UUID ended() {
    UUID application = applicant();
    stored(application, "SELFIE", jpeg());
    publish(STATUS, statusChanged(application, "COMPLETED", nextSequence()));
    return application;
  }

  private static UUID recovery(UUID application, String status, boolean consented) {
    UUID recovery = UUID.randomUUID();
    others().recoveries.put(recovery.toString(), Others.recovery(application, status, consented));
    return recovery;
  }

  private Api.Answer capture(UUID recovery, UUID file, String kind, String token) {
    return api()
        .upload(
            "/v1/recoveries/" + recovery + "/files/" + file + "?kind=" + kind,
            token,
            "image/jpeg",
            jpeg());
  }

  private UUID captured(UUID recovery, String kind) {
    UUID file = UUID.randomUUID();
    var answer = capture(recovery, file, kind, Settings.ISSUER.recovery(recovery));
    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    return file;
  }

  private void changed(UUID application, UUID recovery, String status, long sequence) {
    publish(
        RECOVERY,
        Events.envelope(
            "identity",
            "recovery-status-changed",
            sequence,
            application,
            Map.of("recoveryId", recovery.toString(), "status", status)));
  }

  private static void periodEnds(UUID recovery) {
    owner()
        .sql(
            "update recovery_state set ends_at = now() - interval '2 days'"
                + " where recovery_id = :id and ends_at is not null")
        .param("id", recovery)
        .update();
  }

  private static long files(UUID recovery) {
    return owner()
        .sql("select count(*) from stored_file where recovery_id = :id")
        .param("id", recovery)
        .query(Long.class)
        .single();
  }

  @Test
  @Tag("FLOW-001")
  void captureIsStoredForTheRecoveryAndReadOnceWithGrant() {
    UUID application = ended();
    UUID recovery = recovery(application, "STARTED", true);

    UUID file = captured(recovery, "SELFIE");

    assertThat(objectOf(file)).startsWith("applications/" + application + "/files/");
    var list = api().get("/v1/recoveries/" + recovery + "/files", ekyc());
    assertThat(Contracts.problems("openapi.yaml", "FileList", list.json())).isEmpty();
    assertThat(list.json().get("items")).hasSize(1);
    // The files of the application stay those of onboarding.
    assertThat(api().get("/v1/applications/" + application + "/files", ekyc()).json().get("items"))
        .hasSize(1)
        .allMatch(item -> !item.get("fileId").asString().equals(file.toString()));
    var content = api().get(content(grant(review(), application, file, "review")), review());
    assertThat(content.status()).isEqualTo(200);
    assertThat(audited(application))
        .containsExactly("file-uploaded", "file-uploaded", "read-granted", "file-read");
  }

  @Test
  @Tag("AUTHZ-003")
  void captureNeedsItsRecoveryWaitingWithConsent() {
    UUID application = ended();
    UUID unasked = recovery(application, "STARTED", false);
    UUID checking = recovery(application, "CHECKING", true);
    UUID unknown = UUID.randomUUID();

    assertThat(capture(unasked, UUID.randomUUID(), "SELFIE", token(unasked)).status())
        .isEqualTo(403);
    assertThat(capture(checking, UUID.randomUUID(), "SELFIE", token(checking)).status())
        .isEqualTo(409);
    assertThat(capture(unknown, UUID.randomUUID(), "SELFIE", token(unknown)).status())
        .isEqualTo(404);
    UUID waiting = recovery(application, "STARTED", true);
    assertThat(capture(waiting, UUID.randomUUID(), "ID_FRONT", token(waiting)).status())
        .isEqualTo(415);
    others().failing.put("/v1/recoveries/", 500);
    assertThat(capture(waiting, UUID.randomUUID(), "SELFIE", token(waiting)).status())
        .isEqualTo(503);
    assertThat(files(unasked) + files(checking) + files(waiting)).isZero();
  }

  private static String token(UUID recovery) {
    return Settings.ISSUER.recovery(recovery);
  }

  // SAD-005 Recovery token: it reaches its own recovery and no application.
  @Test
  @Tag("AUTHZ-004")
  void eachTokenReachesOnlyItsOwnPaths() {
    UUID application = ended();
    UUID recovery = recovery(application, "STARTED", true);
    UUID file = UUID.randomUUID();

    assertThat(capture(recovery, file, "SELFIE", token(UUID.randomUUID())).status()).isEqualTo(404);
    assertThat(capture(recovery, file, "SELFIE", customer(application)).status()).isEqualTo(404);
    assertThat(upload(application, file, "SELFIE", jpeg()).status()).isEqualTo(409);
    assertThat(
            api()
                .upload(path(application, file, "SELFIE"), token(recovery), "image/jpeg", jpeg())
                .status())
        .isEqualTo(404);
    assertThat(
            api()
                .get("/v1/applications/" + application + "/terms/" + TERMS, token(recovery))
                .status())
        .isEqualTo(404);
  }

  // PRD-005 AC-021
  @Test
  void capturesOfCancelledRecoveryAreErasedAfterItsPeriodAndOthersAreKept() {
    UUID application = ended();
    UUID cancelled = recovery(application, "STARTED", true);
    UUID completed = recovery(application, "STARTED", true);
    captured(cancelled, "SELFIE");
    captured(completed, "SELFIE");
    changed(application, cancelled, "CANCELLED", 2);
    changed(application, completed, "COMPLETED", 2);
    assertThat(
            owner()
                .sql("select (ends_at - now())::text from recovery_state where recovery_id = :id")
                .param("id", cancelled)
                .query(String.class)
                .single())
        .startsWith("29 days");

    erasure.eraseExpired();
    assertThat(files(cancelled)).as("within the 30 days").isEqualTo(1);

    publish(HOLD_TOPIC, hold(application, 1, "PLACE"));
    periodEnds(cancelled);
    periodEnds(completed);
    erasure.eraseExpired();
    assertThat(files(cancelled)).as("held").isEqualTo(1);

    publish(HOLD_TOPIC, hold(application, 2, "LIFT"));
    erasure.eraseExpired();
    deletions.deletePending();

    assertThat(files(cancelled)).isZero();
    assertThat(files(completed)).isEqualTo(1);
    assertThat(rows("stored_file", application)).isEqualTo(2);
    assertThat(audited(application)).filteredOn("recovery-erased"::equals).hasSize(1);
  }

  @Test
  void erasureOfTheApplicationTakesTheCapturesOfItsRecoveries() {
    UUID application = ended();
    UUID recovery = recovery(application, "STARTED", true);
    captured(recovery, "SELFIE");
    changed(application, recovery, "COMPLETED", 1);
    publish(CLOSED_TOPIC, closed(application, "2019-01-01"));

    erasure.eraseExpired();

    assertThat(files(recovery)).isZero();
    assertThat(rows("recovery_state", application)).isZero();
    assertThat(api().get("/v1/recoveries/" + recovery + "/files", ekyc()).json().get("items"))
        .isEmpty();
    assertThat(rows("stored_file", application)).isZero();
  }
}
