package com.kbi.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LegalHoldRequestTest {
  private static final LegalHoldRequest REQUEST =
      new LegalHoldRequest(
          UUID.randomUUID(),
          UUID.randomUUID(),
          new HoldTerms(HoldChange.PLACE, HoldReason.DISPUTE, "CASE-1"),
          new Signoff("first", Instant.EPOCH),
          null);

  @Test
  void secondPersonConfirmsOnce() {
    var confirmed = REQUEST.confirmedBy(new Signoff("second", Instant.EPOCH));

    assertThat(confirmed.confirmed()).isEqualTo(new Signoff("second", Instant.EPOCH));
    assertThatThrownBy(() -> confirmed.confirmedBy(new Signoff("third", Instant.EPOCH)))
        .isInstanceOf(HoldConflictException.class);
  }

  @Test
  void thePersonWhoAskedCannotConfirm() {
    assertThatThrownBy(() -> REQUEST.confirmedBy(new Signoff("first", Instant.EPOCH)))
        .isInstanceOf(SamePersonException.class);
  }
}
