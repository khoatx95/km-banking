package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.document.application.port.in.SigningUseCase;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The customer signs the terms that they saw (PRD-001 FR-022). */
class SigningIT extends Stack {
  @Autowired SigningUseCase signings;

  @AfterEach
  void repair() {
    others().reset();
  }

  /**
   * The provider says that the customer signed, and the signing is finished. The event is in the
   * inbox before the signed terms and their evidence are stored, so the state is what says so.
   */
  private void signed(UUID application, UUID command, UUID operation) {
    publish(ANSWERED, answered(application, operation, "SUCCEEDED"));
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> signingState(application, command).equals("SIGNED"));
  }

  private byte[] read(UUID application, String kind) {
    var list = api().get("/v1/applications/" + application + "/files", review()).json();
    UUID file =
        list.get("items")
            .valueStream()
            .filter(item -> item.get("kind").asString().equals(kind))
            .map(item -> UUID.fromString(item.get("fileId").asString()))
            .findFirst()
            .orElseThrow();
    return api().download(content(grant(review(), application, file, "review")), review()).body();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void signedTermsAreKeptWithTheirEvidenceBeforeTheResultIsPublished() {
    UUID application = applicant();
    UUID command = UUID.randomUUID();

    UUID operation = started(application, command);
    assertThat(signingState(application, command)).isEqualTo("STARTED");
    assertThat(events(application, SIGNED)).isEmpty();
    signed(application, command, operation);

    JsonAssert.signed(events(application, SIGNED).getLast(), command, TERMS_DIGEST);
    assertThat(new String(read(application, "SIGNED_TERMS"), StandardCharsets.UTF_8))
        .startsWith("Terms and conditions")
        .contains("version local-1");
    assertThat(new String(read(application, "SIGNATURE_EVIDENCE"), StandardCharsets.UTF_8))
        .contains("c2lnbmVk");
    assertThat(audited(application))
        .containsSubsequence("signing-started", "signing-answered", "terms-signed");
    var sent = others().received("e-signature/signings").getLast();
    assertThat(sent.body()).contains(TERMS_DIGEST).contains("NGUYEN VAN A");
  }

  @Test
  void commandRepeatedAfterSigningPublishesTheResultAgain() {
    UUID application = applicant();
    UUID command = UUID.randomUUID();
    signed(application, command, started(application, command));

    publish(SIGNING, signing(application, command, TERMS_DIGEST));

    assertThat(events(application, SIGNED)).hasSize(2);
    assertThat(rows("signing", application)).isEqualTo(1);
  }

  @Test
  void termsThatTheCustomerDidNotSeeAreNeverSigned() {
    UUID application = applicant();
    int asked = others().received("e-signature/signings").size();

    publish(SIGNING, signing(application, UUID.randomUUID(), "0".repeat(64)));

    assertThat(others().received("e-signature/signings")).hasSize(asked);
    assertThat(rows("signing", application)).isZero();
    assertThat(events(application, SIGNED)).isEmpty();
  }

  @Test
  void refusedSigningPublishesNothing() {
    UUID application = applicant();
    UUID command = UUID.randomUUID();

    publish(ANSWERED, answered(application, started(application, command), "DECLINED"));

    assertThat(signingState(application, command)).isEqualTo("DECLINED");
    assertThat(events(application, SIGNED)).isEmpty();
    assertThat(rows("stored_file", application)).isZero();
  }

  @Test
  @Tag("RES-009")
  @Tag("REGR-04")
  void unreachableProviderPostponesAndTheRepeatedCommandStarts() {
    UUID application = applicant();
    UUID command = UUID.randomUUID();
    others().failing.put("e-signature/signings", 503);
    int asked = others().received("e-signature/signings").size();
    Events.publish(SIGNING, signing(application, command, TERMS_DIGEST));
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> others().received("e-signature/signings").size() > asked);
    assertThat(rows("signing", application)).isZero();
    others().reset();

    publish(SIGNING, signing(application, command, TERMS_DIGEST));

    assertThat(signingState(application, command)).isEqualTo("STARTED");
  }

  @Test
  @Tag("JOB-007")
  void signatureWithoutItsEvidenceIsFinishedByTheNextRun() {
    UUID application = applicant();
    UUID command = UUID.randomUUID();
    UUID operation = started(application, command);
    others().failing.put("evidence-requests", 503);
    int asked = others().received("evidence-requests").size();
    publish(ANSWERED, answered(application, operation, "SUCCEEDED"));
    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> others().received("evidence-requests").size() > asked);
    assertThat(signingState(application, command)).isEqualTo("CONFIRMED");
    assertThat(events(application, SIGNED)).isEmpty();
    others().reset();

    signings.finishConfirmed();

    assertThat(signingState(application, command)).isEqualTo("SIGNED");
    assertThat(events(application, SIGNED)).hasSize(1);
    assertThat(signings.finishConfirmed()).isZero();
  }

  @Test
  void voidedTermsStayOnFileAndCountNoMore() {
    UUID application = applicant();
    UUID command = UUID.randomUUID();
    signed(application, command, started(application, command));
    UUID voiding = UUID.randomUUID();

    publish(VOIDING, voiding(application, voiding));

    assertThat(signingState(application, command)).isEqualTo("VOIDED");
    assertThat(newest(application, VOIDED).get("commandId").asString())
        .isEqualTo(voiding.toString());
    assertThat(rows("stored_file", application)).isEqualTo(2);
    assertThat(audited(application)).contains("terms-voided");
  }
}
