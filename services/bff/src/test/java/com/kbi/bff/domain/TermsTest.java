package com.kbi.bff.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TermsTest {
  private static final byte[] TEXT = "Điều khoản\r\n".getBytes(StandardCharsets.UTF_8);

  @Test
  void theTextIsReturnedOnlyUnderItsOwnDigest() {
    var right = new TermsReference("v1", Terms.sha256(TEXT));

    assertThat(Terms.of(right, TEXT).orElseThrow().text()).isEqualTo("Điều khoản\r\n");
    assertThat(Terms.of(new TermsReference("v1", "0".repeat(64)), TEXT)).isEmpty();
    byte[] broken = {(byte) 0xc3};
    assertThat(Terms.of(new TermsReference("v1", Terms.sha256(broken)), broken)).isEmpty();
  }

  @Test
  void referenceOfAnotherShapeIsRefused() {
    String digest = Terms.sha256(TEXT);

    assertThatThrownBy(() -> new TermsReference("", digest)).isInstanceOf(RefusedException.class);
    assertThatThrownBy(() -> new TermsReference("../v1", digest))
        .isInstanceOf(RefusedException.class);
    assertThatThrownBy(() -> new TermsReference("v1", digest.substring(1)))
        .isInstanceOf(RefusedException.class);
  }

  @Test
  void onlyListedReasonsReachTheApp() {
    assertThat(Reasons.neutral("CODE_WRONG")).isEqualTo("CODE_WRONG");
    assertThat(Reasons.neutral("SANCTIONS_HIT")).isEqualTo(Reasons.GENERAL);
    assertThat(Reasons.neutral(null)).isEqualTo(Reasons.GENERAL);
  }

  @Test
  void onlyStepsWithoutAnAppTokenUseBffsOwnToken() {
    assertThat(Step.values())
        .filteredOn(step -> step.proof() == Step.Proof.SERVICE)
        .containsExactly(
            Step.SEND_CODE,
            Step.CONFIRM_CODE,
            Step.START,
            Step.CHALLENGE,
            Step.STEP_TOKEN,
            Step.SEND_RECOVERY_CODE,
            Step.CONFIRM_RECOVERY_CODE,
            Step.SUSPEND,
            Step.START_RECOVERY,
            Step.RECOVERY_CHALLENGE,
            Step.RECOVERY_TOKEN,
            Step.OLD_DEVICE_CHALLENGE,
            Step.RECOVERY_CONFIRMATION,
            Step.RECOVERY_OBJECTION,
            Step.AUTHENTICATION_CHALLENGE,
            Step.AUTHENTICATION);
  }
}
