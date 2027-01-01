package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The terms and consent texts that the app shows (PRD-004 FR-008, AC-008). */
class TextsIT extends Stack {
  private static final String TERMS = "/v1/applications/" + ID + "/terms";
  private static final String TEXT = "Terms of the account.\nĐiều khoản — second line.\n";

  @Autowired MeterRegistry metrics;

  private void terms(String digest, byte[] text) {
    ONBOARDING.answer =
        ("{\"version\":\"local-1\",\"digest\":\"" + digest + "\"}")
            .getBytes(StandardCharsets.UTF_8);
    DOCUMENT.contentType = "text/plain;charset=UTF-8";
    DOCUMENT.answer = text;
  }

  private double mismatches() {
    var counter = metrics.find("kbi.bff.terms.mismatches").counter();
    return counter == null ? 0 : counter.count();
  }

  private HttpResponse<String> read() {
    return send(customer(TERMS).GET());
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("EXT-005")
  @Tag("CONTRACT-002")
  void theTextComesWithTheDigestThatIsSigned() {
    byte[] bytes = TEXT.getBytes(StandardCharsets.UTF_8);
    String digest = Upstream.hash(bytes);
    terms(digest, bytes);

    var answer = read();

    assertThat(answer.statusCode()).isEqualTo(200);
    assertThat(Contracts.problems("TermsText", answer.body())).isEmpty();
    var found = Contracts.JSON.readTree(answer.body());
    assertThat(found.get("version").asString()).isEqualTo("local-1");
    assertThat(found.get("digest").asString()).isEqualTo(digest);
    assertThat(Upstream.hash(found.get("text").asString().getBytes(StandardCharsets.UTF_8)))
        .isEqualTo(digest);
    assertThat(ONBOARDING.last().path()).isEqualTo("/v1/applications/" + ID + "/terms");
    assertThat(DOCUMENT.last().path()).isEqualTo("/v1/applications/" + ID + "/terms/local-1");
    assertThat(ONBOARDING.last().headers().get("authorization")).isEqualTo(APP_TOKEN);
    assertThat(DOCUMENT.last().headers().get("authorization")).isEqualTo(APP_TOKEN);
    assertThat(KEYCLOAK.received).isEmpty();
  }

  @Test
  @Tag("ERR-003")
  @Tag("EXT-008")
  @Tag("OBS-003")
  void onlyTheSignedTextIsShown() {
    final double before = mismatches();
    terms("0".repeat(64), TEXT.getBytes(StandardCharsets.UTF_8));
    var other = read();
    byte[] notText = {(byte) 0xff, (byte) 0xfe, 0x41};
    terms(Upstream.hash(notText), notText);
    var unreadable = read();

    for (var answer : java.util.List.of(other, unreadable)) {
      assertThat(answer.statusCode()).isEqualTo(503);
      assertThat(answer.body()).doesNotContain("Terms of the account");
    }
    assertThat(mismatches()).isEqualTo(before + 2);
  }

  @Test
  @Tag("EXT-008")
  void anUnreadableReferenceIsUnavailable() {
    for (String reference : new String[] {"not JSON", "{}", "{\"version\":\"a b\"}"}) {
      ONBOARDING.answer = reference.getBytes(StandardCharsets.UTF_8);
      assertThat(read().statusCode()).isEqualTo(503);
    }
    assertThat(DOCUMENT.received).isEmpty();
  }

  @Test
  @Tag("EXT-006")
  void refusalOfAnOwnerComesThrough() {
    ONBOARDING.status = 404;

    assertThat(read().statusCode()).isEqualTo(404);
    assertThat(DOCUMENT.received).isEmpty();
  }

  @Test
  @Tag("API-001")
  @Tag("AUTHZ-006")
  void theConsentTextsArePublicWithVersionAndDigest() {
    var answer = send(request("/v1/consent-texts").GET());

    assertThat(answer.statusCode()).isEqualTo(200);
    assertThat(Contracts.problems("ConsentTexts", answer.body())).isEmpty();
    var texts = Contracts.JSON.readTree(answer.body()).get("texts");
    assertThat(texts.size()).isEqualTo(4);
    for (var text : texts) {
      assertThat(text.get("version").asString()).isEqualTo("local-1");
      assertThat(text.get("digest").asString())
          .isEqualTo(Upstream.hash(text.get("text").asString().getBytes(StandardCharsets.UTF_8)));
    }
    assertThat(ONBOARDING.received).isEmpty();
  }
}
