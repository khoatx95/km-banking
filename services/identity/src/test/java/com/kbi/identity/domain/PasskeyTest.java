package com.kbi.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasskeyTest {
  private static Passkey passkey(long signCount) {
    return new Passkey("id", "key", signCount);
  }

  @Test
  void theCounterMustIncreaseUnlessTheAuthenticatorKeepsNone() {
    assertThat(passkey(0).acceptsCounter(0)).isTrue();
    assertThat(passkey(0).acceptsCounter(1)).isTrue();
    assertThat(passkey(5).acceptsCounter(6)).isTrue();
    assertThat(passkey(5).acceptsCounter(5)).isFalse();
    assertThat(passkey(5).acceptsCounter(0)).isFalse();
  }
}
