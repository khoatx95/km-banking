package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The text of the terms as the app reads it (PRD-004 FR-008, FR-010). */
class TermsIT extends Stack {
  private static String terms(UUID application, String version) {
    return "/v1/applications/" + application + "/terms/" + version;
  }

  @Test
  @Tag("API-001")
  @Tag("CONTRACT-001")
  void theTextHasTheDigestThatIsSigned() throws NoSuchAlgorithmException {
    UUID application = applicant();

    var answer = api().get(terms(application, TERMS), customer(application));

    assertThat(answer.status()).as(answer.body()).isEqualTo(200);
    assertThat(answer.header("Content-Type")).isEqualToIgnoringCase("text/plain;charset=UTF-8");
    assertThat(answer.header("Cache-Control")).contains("no-store");
    byte[] received = answer.body().getBytes(StandardCharsets.UTF_8);
    assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(received)))
        .isEqualTo(TERMS_DIGEST);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-03")
  @Tag("AUTHN-003")
  void onlyTheApplicantOfTheApplicationReadsIt() {
    UUID application = applicant();
    String path = terms(application, TERMS);

    assertThat(api().get(path, null).status()).isEqualTo(401);
    assertThat(api().get(path, ekyc()).status()).isEqualTo(401);
    assertThat(api().get(path, Settings.ISSUER.step(application, "onboarding", 300)).status())
        .isEqualTo(401);
    assertThat(api().get(path, customer(UUID.randomUUID())).status()).isEqualTo(404);
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void anotherVersionIsNotFound() {
    UUID application = applicant();

    var answer = api().get(terms(application, "local-0"), customer(application));

    assertThat(answer.status()).isEqualTo(404);
    assertThat(answer.json().get("reason").asString()).isEqualTo("UNKNOWN");
  }
}
