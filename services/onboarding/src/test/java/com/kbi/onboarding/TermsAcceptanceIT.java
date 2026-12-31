package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

/** The acceptance of the terms before they are signed (PRD-004 FR-010, FR-011). */
@TestPropertySource(properties = "onboarding.features.terms-acceptance-enabled=true")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TermsAcceptanceIT extends Stack {
  private static final String SIGNING = "onboarding.signing-requested.v1";

  private static String body(String version, String digest) {
    return "{\"version\":\"" + version + "\",\"digest\":\"" + digest + "\"}";
  }

  private static String current() {
    return body(Settings.TERMS_VERSION, Settings.TERMS_DIGEST);
  }

  private UUID approved() {
    UUID application = screened();
    answerDecision(application, "APPROVE");
    return application;
  }

  private Api.Answer accept(UUID application, String key, String body) {
    return step(application, "terms-acceptances", key, body);
  }

  private String nextAction(UUID application) {
    return api()
        .get(path(application, ""), customer(application))
        .json()
        .get("nextAction")
        .asString();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("CONTRACT-001")
  void nothingIsSignedUntilTheCustomerAccepts() {
    UUID application = approved();

    assertThat(status(application)).isEqualTo("SIGNING_PENDING");
    assertThat(nextAction(application)).isEqualTo("SIGN_TERMS");
    assertThat(events(application, SIGNING)).isEmpty();
    var terms = api().get(path(application, "terms"), customer(application));
    assertThat(terms.json().get("version").asString()).isEqualTo(Settings.TERMS_VERSION);
    assertThat(terms.json().get("digest").asString()).isEqualTo(Settings.TERMS_DIGEST);

    var accepted = accept(application, "accept-1", current());

    assertThat(accepted.status()).as(accepted.body()).isEqualTo(200);
    assertThat(accepted.json().get("nextAction").asString()).isEqualTo("WAIT");
    assertThat(events(application, SIGNING)).hasSize(1);
    assertThat(events(application, SIGNING).get(0)).contains(Settings.TERMS_DIGEST);
    assertThat(rows("terms_acceptance", application)).isOne();
    assertThat(audited(application)).contains("terms-accepted");

    answerSigning(application);

    assertThat(status(application)).isEqualTo("PROVISIONING");
  }

  @Test
  @Tag("TX-008")
  void acceptanceDoesNotRestartTheSigningLimit() {
    UUID application = approved();
    var before = due(application);

    accept(application, "accept-1", current());

    assertThat(due(application)).isEqualTo(before);
    timePasses(application);
    assertThat(status(application)).isEqualTo("EXPIRED");
  }

  private String due(UUID application) {
    return owner()
        .sql(
            "select due_at::text from workflow_timer where application_id = :id and timer_kind ="
                + " 'SIGNING_LIMIT'")
        .param("id", application)
        .query(String.class)
        .single();
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  @Tag("API-003")
  void repeatReturnsTheFirstAnswerAndAnythingElseIsRefused() {
    UUID application = approved();
    var first = accept(application, "accept-1", current());

    var repeat = accept(application, "accept-1", current());
    var again = accept(application, "accept-2", current());
    var reused = accept(application, "accept-1", body(Settings.TERMS_VERSION, "b".repeat(64)));

    assertThat(repeat.body()).isEqualTo(first.body());
    assertThat(again.status()).isEqualTo(409);
    assertThat(reused.status()).isEqualTo(409);
    assertThat(reused.json().get("reason").asString()).isEqualTo("KEY_REUSED");
    assertThat(events(application, SIGNING)).hasSize(1);
  }

  @Test
  @Tag("FLOW-002")
  @Tag("INPUT-01")
  void otherTermsAndOtherStatusesAreRefused() {
    UUID application = approved();
    UUID early = screened();

    var other = accept(application, "other", body(Settings.TERMS_VERSION, "b".repeat(64)));
    var tooEarly = accept(early, "early", current());
    var broken = accept(application, "broken", body("x y", "short"));

    assertThat(other.status()).isEqualTo(409);
    assertThat(other.json().get("reason").asString()).isEqualTo("NOT_ALLOWED_NOW");
    assertThat(tooEarly.status()).isEqualTo(409);
    assertThat(broken.status()).isEqualTo(400);
    assertThat(rows("terms_acceptance", application)).isZero();
    assertThat(events(application, SIGNING)).isEmpty();
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-03")
  void onlyTheApplicantOfTheApplicationReadsAndAccepts() {
    UUID application = approved();
    String stranger = customer(UUID.randomUUID());

    assertThat(api().get(path(application, "terms"), stranger).status()).isEqualTo(404);
    assertThat(
            api().keyed(path(application, "terms-acceptances"), stranger, "k", current()).status())
        .isEqualTo(404);
    assertThat(api().get(path(application, "terms"), bff()).status()).isEqualTo(401);
  }
}
