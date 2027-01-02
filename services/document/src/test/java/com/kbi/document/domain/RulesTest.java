package com.kbi.document.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RulesTest {
  private static final UUID APPLICATION = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");

  private static byte[] bytes(int... values) {
    byte[] bytes = new byte[values.length];
    for (int i = 0; i < values.length; i++) {
      bytes[i] = (byte) values[i];
    }
    return bytes;
  }

  private static byte[] text(String value) {
    return value.getBytes(StandardCharsets.UTF_8);
  }

  @Test
  void theTypeIsToldFromTheContent() {
    assertThat(MediaType.of(bytes(0xFF, 0xD8, 0xFF, 0))).contains(MediaType.JPEG);
    assertThat(MediaType.of(bytes(0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n')))
        .contains(MediaType.PNG);
    assertThat(MediaType.of(text("{\"a\":1}"))).contains(MediaType.JSON);
    assertThat(MediaType.of(text("%PDF-1.7"))).contains(MediaType.PDF);
    assertThat(MediaType.of(bytes(0xFF, 0xD8))).isEmpty();
    assertThat(MediaType.of(text("words"))).isEmpty();
  }

  @Test
  void eachKindTakesItsTypesAndNamesItsConsent() {
    assertThat(FileKind.SELFIE.consent()).contains(ConsentPurpose.BIOMETRIC);
    assertThat(FileKind.ID_FRONT.consent()).contains(ConsentPurpose.IDENTITY_DOCUMENT);
    assertThat(FileKind.SELFIE.accepts(MediaType.PNG)).isTrue();
    assertThat(FileKind.SELFIE.accepts(MediaType.JSON)).isFalse();
    assertThat(FileKind.CHIP.accepts(MediaType.JSON)).isTrue();
    assertThat(FileKind.SIGNED_TERMS.consent()).isEmpty();
  }

  @Test
  void fileKnowsItsOwnContent() {
    UUID id = UUID.randomUUID();
    var file = new StoredFile(id, APPLICATION, FileKind.SELFIE, MediaType.JPEG, "d", 3, NOW, null);
    var same = new StoredFile(id, APPLICATION, FileKind.SELFIE, MediaType.JPEG, "d", 3, NOW, null);
    var other = new StoredFile(id, APPLICATION, FileKind.SELFIE, MediaType.JPEG, "e", 3, NOW, null);

    assertThat(file.sameContent(same)).isTrue();
    assertThat(file.sameContent(other)).isFalse();
  }

  @Test
  void callerNamesOnlyItsReaders() {
    assertThat(ReadGrant.mayName("ekyc", "integration")).isTrue();
    assertThat(ReadGrant.mayName("ekyc", "ekyc")).isTrue();
    assertThat(ReadGrant.mayName("review", "review")).isTrue();
    assertThat(ReadGrant.mayName("review", "integration")).isFalse();
    assertThat(ReadGrant.mayName("integration", "integration")).isFalse();
    assertThat(ReadGrant.LIFETIME.toSeconds()).isEqualTo(60);
  }

  @Test
  void termsCopyTheirContentAndNeedAnApprover() {
    byte[] content = text("words");
    var terms = new Terms("1", "digest", "approver", NOW, content);
    content[0] = 'W';
    terms.content()[1] = 'O';

    assertThat(new String(terms.content(), StandardCharsets.UTF_8)).isEqualTo("words");
    assertThatThrownBy(() -> new Terms("", "digest", "approver", NOW, text("x")))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new Terms("1", "digest", " ", NOW, text("x")))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void signingKeepsItsNamesWhenItsStateChanges() {
    var signing =
        new Signing(
            APPLICATION,
            UUID.randomUUID(),
            "1",
            "digest",
            SigningState.STARTED,
            UUID.randomUUID(),
            "reference");

    var next = signing.in(SigningState.CONFIRMED);

    assertThat(next.state()).isEqualTo(SigningState.CONFIRMED);
    assertThat(next.commandId()).isEqualTo(signing.commandId());
    assertThat(next.operationId()).isEqualTo(signing.operationId());
    assertThat(next.providerReference()).isEqualTo("reference");
  }

  @Test
  void thePeriodFollowsTheStatusAndTheDecision() {
    assertThat(Retention.endOf("REJECTED", true, NOW)).contains(NOW.plus(Retention.AFTER_DECISION));
    assertThat(Retention.endOf("FAILED", true, NOW)).contains(NOW.plus(Retention.AFTER_DECISION));
    assertThat(Retention.endOf("CANCELLED", false, NOW)).contains(NOW.plus(Retention.AFTER_DRAFT));
    assertThat(Retention.endOf("EXPIRED", true, NOW)).contains(NOW.plus(Retention.AFTER_DECISION));
    assertThat(Retention.endOf("COMPLETED", true, NOW)).isEmpty();
    assertThat(Retention.endOf("DRAFT", false, NOW)).isEmpty();
  }

  @Test
  void everyKindTakesOnlyTheTypesOfItsContent() {
    for (FileKind kind : FileKind.values()) {
      Set<MediaType> taken =
          switch (kind) {
            case ID_FRONT, ID_BACK, SELFIE, PORTRAIT -> Set.of(MediaType.JPEG, MediaType.PNG);
            case CHIP, SIGNATURE_EVIDENCE -> Set.of(MediaType.JSON);
            case SIGNED_TERMS -> Set.of(MediaType.TEXT, MediaType.PDF);
          };
      for (MediaType type : MediaType.values()) {
        assertThat(kind.accepts(type)).as("%s as %s", type, kind).isEqualTo(taken.contains(type));
      }
    }
  }

  @Test
  void everyTypeHasItsContentTypeAndTermsKeepWhoApprovedWhat() {
    assertThat(Arrays.stream(MediaType.values()).map(MediaType::value))
        .containsExactly(
            "image/jpeg",
            "image/png",
            "application/json",
            "application/pdf",
            "text/plain;charset=UTF-8");
    var terms = new Terms("1", "digest", "approver", NOW, text("words"));
    assertThat(terms.version()).isEqualTo("1");
    assertThat(terms.digest()).isEqualTo("digest");
    assertThat(terms.approver()).isEqualTo("approver");
  }
}
