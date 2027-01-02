package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The consent to a recovery, which identity records for one recovery (PRD-005 FR-010). */
class RecoveryConsentIT extends Stack {
  private static String identity() {
    return Settings.ISSUER.service("identity");
  }

  private Api.Answer recoveryConsent(String token, UUID application, UUID recovery, String key) {
    return api()
        .keyed(
            path(application, "recovery-consents"),
            token,
            key,
            "{\"recoveryId\":\"" + recovery + "\",\"textVersion\":\"v1\"}");
  }

  @Test
  @Tag("FLOW-001")
  @Tag("CONTRACT-001")
  void eachRecoveryGetsItsOwnConsent() {
    UUID application = consented();
    UUID first = UUID.randomUUID();

    var recorded = recoveryConsent(identity(), application, first, "recovery-1");
    var next = recoveryConsent(identity(), application, UUID.randomUUID(), "recovery-2");

    assertThat(recorded.status()).as(recorded.body()).isEqualTo(201);
    assertThat(Contracts.problems("openapi.yaml", "RecoveryConsent", recorded.json())).isEmpty();
    assertThat(recorded.json().get("recoveryId").asString()).isEqualTo(first.toString());
    assertThat(next.status()).isEqualTo(201);
    assertThat(next.json().get("consentId")).isNotEqualTo(recorded.json().get("consentId"));
    assertThat(audited(application)).filteredOn("consent-recorded"::equals).hasSize(4);
    // The list is of onboarding: its readers know no consent to a recovery.
    var listed = api().get(path(application, "consents"), onboarding()).json().get("items");
    assertThat(listed).hasSize(2);
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  void repeatReturnsTheRecordedConsentAndAnotherRecoveryUnderTheKeyIsRefused() {
    UUID application = consented();
    UUID recovery = UUID.randomUUID();
    var recorded = recoveryConsent(identity(), application, recovery, "recovery-1");

    var repeated = recoveryConsent(identity(), application, recovery, "recovery-1");
    var otherKey = recoveryConsent(identity(), application, recovery, "recovery-3");
    var changed = recoveryConsent(identity(), application, UUID.randomUUID(), "recovery-1");

    assertThat(repeated.status()).isEqualTo(200);
    assertThat(repeated.body()).isEqualTo(recorded.body());
    assertThat(otherKey.status()).isEqualTo(200);
    assertThat(otherKey.body()).isEqualTo(recorded.body());
    assertThat(changed.status()).isEqualTo(409);
  }

  @Test
  @Tag("AUTHZ-002")
  void onlyIdentityRecordsItAndTheOrdinaryOperationRefusesThePurpose() {
    UUID application = consented();

    assertThat(recoveryConsent(onboarding(), application, UUID.randomUUID(), "r-1").status())
        .isEqualTo(403);
    assertThat(consent(application, "RECOVERY", "r-2").status()).isEqualTo(400);
    assertThat(
            api()
                .keyed(
                    path(application, "consents"),
                    identity(),
                    "r-3",
                    consentBody("BIOMETRIC", "v1"))
                .status())
        .isEqualTo(403);
  }
}
